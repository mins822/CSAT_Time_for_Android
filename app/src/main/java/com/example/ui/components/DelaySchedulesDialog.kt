package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SoundSchedule
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.Calendar

enum class DelayMode {
    RELATIVE_CURRENT_TIME, // 현재 시각 기준
    RELATIVE_ALARM_TIME,   // 각 알람 시각 기준
    ABSOLUTE_TIME          // 지정 시각 기준
}

private enum class DelayNumericField {
    Hour, Minute, Offset
}

private fun TextFieldValue.selectAll(): TextFieldValue =
    copy(selection = TextRange(0, text.length))

private fun digitsOnly(text: String, maxLen: Int): String {
    return text.filter(Char::isDigit).take(maxLen)
}

private fun hour24From12(hour12: Int, isAm: Boolean): Int {
    return if (isAm) {
        if (hour12 == 12) 0 else hour12
    } else {
        if (hour12 == 12) 12 else hour12 + 12
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DelaySchedulesDialog(
    selectedSchedules: List<SoundSchedule>,
    onApplyDelay: (mode: DelayMode, offsetMinutes: Int, absoluteHour: Int, absoluteMinute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val count = selectedSchedules.size

    val calendar = Calendar.getInstance()
    val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
    val currentMinute = calendar.get(Calendar.MINUTE)

    var delayMode by remember { mutableStateOf(DelayMode.RELATIVE_ALARM_TIME) }
    var offsetMinutes by remember { mutableIntStateOf(10) }

    var isAm by remember { mutableStateOf(currentHour < 12) }
    var selectedHour12 by remember {
        val h = currentHour % 12
        mutableIntStateOf(if (h == 0) 12 else h)
    }
    var selectedMinute by remember { mutableIntStateOf(currentMinute) }

    var offsetTextFieldValue by remember {
        val t = offsetMinutes.toString()
        mutableStateOf(TextFieldValue(text = t, selection = TextRange(t.length)))
    }

    var hourTextFieldValue by remember {
        val t = selectedHour12.toString()
        mutableStateOf(TextFieldValue(text = t, selection = TextRange(t.length)))
    }
    var minuteTextFieldValue by remember {
        val t = String.format("%02d", selectedMinute)
        mutableStateOf(TextFieldValue(text = t, selection = TextRange(t.length)))
    }

    var activeNumericField by remember { mutableStateOf<DelayNumericField?>(null) }

    val sharedPrefs = remember { context.getSharedPreferences("app_settings", Context.MODE_PRIVATE) }
    var keepIntervalOption by remember {
        mutableStateOf(sharedPrefs.getBoolean("delay_absolute_keep_interval", true))
    }

    val focusManager = LocalFocusManager.current

    val offsetFocusRequester = remember { FocusRequester() }
    val hourFocusRequester = remember { FocusRequester() }
    val minuteFocusRequester = remember { FocusRequester() }

    val emptyTextToolbar = remember {
        object : TextToolbar {
            override val status: TextToolbarStatus get() = TextToolbarStatus.Hidden
            override fun hide() {}
            override fun showMenu(
                rect: Rect,
                onCopyRequested: (() -> Unit)?,
                onPasteRequested: (() -> Unit)?,
                onCutRequested: (() -> Unit)?,
                onSelectAllRequested: (() -> Unit)?
            ) {}
        }
    }

    val isKo = isKoreanLocale()
    val formattedCurrentTime = remember(currentHour, currentMinute, isKo) {
        val amPm = AppLocale.formatAmPm(currentHour >= 12, isKo)
        val h12 = if (currentHour % 12 == 0) 12 else currentHour % 12
        if (isKo) "$amPm $h12:${String.format("%02d", currentMinute)}" else "$h12:${String.format("%02d", currentMinute)} $amPm"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Snooze,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = tr("선택한 예약 미루기", "Delay Selected Schedules"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr("선택한 ${count}개 예약의 시각을 일괄 변경합니다", "Bulk adjust the time of $count selected schedules"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            CompositionLocalProvider(
                LocalTextToolbar provides emptyTextToolbar,
                LocalTextSelectionColors provides TextSelectionColors(
                    handleColor = Color.Transparent,
                    backgroundColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // ⚡ 1. 퀵 프리셋 버튼 (상단)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                10 to tr("10분 뒤", "+10m"),
                                30 to tr("30분 뒤", "+30m"),
                                60 to tr("1시간 뒤", "+1h"),
                                1440 to tr("내일 이 시각", "Tomorrow")
                            ).forEach { (mins, label) ->
                                val isSelected = (delayMode != DelayMode.ABSOLUTE_TIME && offsetMinutes == mins)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        // Preserve RELATIVE_ALARM_TIME if already selected, otherwise default to RELATIVE_CURRENT_TIME
                                        if (delayMode != DelayMode.RELATIVE_ALARM_TIME) {
                                            delayMode = DelayMode.RELATIVE_CURRENT_TIME
                                        }
                                        offsetMinutes = mins
                                        val t = mins.toString()
                                        offsetTextFieldValue = TextFieldValue(text = t, selection = TextRange(t.length))
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // 🎯 2. 미루기 방식 선택
                    Column {
                        Text(
                            text = tr("미루기 기준 선택", "Delay Mode"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SegmentedButton(
                                selected = delayMode == DelayMode.ABSOLUTE_TIME,
                                onClick = { delayMode = DelayMode.ABSOLUTE_TIME },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                            ) {
                                Text(tr("시간 기준 미루기", "Set Target Time"), fontSize = 12.sp)
                            }
                            SegmentedButton(
                                selected = delayMode == DelayMode.RELATIVE_ALARM_TIME,
                                onClick = { delayMode = DelayMode.RELATIVE_ALARM_TIME },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                            ) {
                                Text(tr("각 예약 시각 미루기", "Shift Each Time"), fontSize = 12.sp)
                            }
                        }
                    }

                    // 📌 모드별 상세 설정 UI
                    if (delayMode == DelayMode.RELATIVE_ALARM_TIME || delayMode == DelayMode.RELATIVE_CURRENT_TIME) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (delayMode == DelayMode.RELATIVE_ALARM_TIME) {
                                        tr("각 예약이 설정된 시각 기준 (상대 시간)", "Relative to each schedule's time")
                                    } else {
                                        tr("현재 시각 ($formattedCurrentTime) 기준", "Relative to now ($formattedCurrentTime)")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    FilledIconButton(
                                        onClick = {
                                            if (offsetMinutes > 5) {
                                                offsetMinutes -= 5
                                                val t = offsetMinutes.toString()
                                                offsetTextFieldValue = TextFieldValue(text = t, selection = TextRange(t.length))
                                            }
                                        },
                                        modifier = Modifier.size(40.dp),
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = tr("줄이기", "Decrease"))
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    // Offset Direct Input Box
                                    Box(
                                        modifier = Modifier
                                            .width(110.dp)
                                            .height(72.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                            .clickable { offsetFocusRequester.requestFocus() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            BasicTextField(
                                                value = offsetTextFieldValue,
                                                onValueChange = { tfv ->
                                                    val digits = digitsOnly(tfv.text, 4)

                                                    if (digits.isEmpty()) {
                                                        offsetMinutes = 0
                                                        offsetTextFieldValue = TextFieldValue("", selection = TextRange(0))
                                                        return@BasicTextField
                                                    }

                                                    val parsed = digits.toIntOrNull()?.coerceIn(0, 1440) ?: 0
                                                    offsetMinutes = parsed

                                                    val displayText = parsed.toString()
                                                    offsetTextFieldValue = TextFieldValue(
                                                        text = displayText,
                                                        selection = TextRange(displayText.length)
                                                    )
                                                },
                                                modifier = Modifier
                                                    .focusRequester(offsetFocusRequester)
                                                    .onFocusChanged { state ->
                                                        if (state.isFocused) {
                                                            activeNumericField = DelayNumericField.Offset
                                                            offsetTextFieldValue = offsetTextFieldValue.selectAll()
                                                        } else if (activeNumericField == DelayNumericField.Offset) {
                                                            activeNumericField = null
                                                            if (offsetMinutes == 0) {
                                                                offsetMinutes = 10
                                                            }
                                                            val text = offsetMinutes.toString()
                                                            offsetTextFieldValue = TextFieldValue(
                                                                text = text,
                                                                selection = TextRange(text.length)
                                                            )
                                                        }
                                                    },
                                                textStyle = TextStyle(
                                                    fontSize = 36.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    textAlign = TextAlign.Center
                                                ),
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Text(
                                        text = tr("분 뒤", "min later"),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )

                                    Spacer(modifier = Modifier.width(12.dp))

                                    FilledIconButton(
                                        onClick = {
                                            offsetMinutes += 5
                                            val t = offsetMinutes.toString()
                                            offsetTextFieldValue = TextFieldValue(text = t, selection = TextRange(t.length))
                                        },
                                        modifier = Modifier.size(40.dp),
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = tr("늘리기", "Increase"))
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // 분 선택 퀵 칩
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(5, 10, 15, 30, 45, 60, 120).forEach { mins ->
                                        SuggestionChip(
                                            onClick = {
                                                offsetMinutes = mins
                                                val t = mins.toString()
                                                offsetTextFieldValue = TextFieldValue(text = t, selection = TextRange(t.length))
                                            },
                                            label = {
                                                Text(
                                                    text = if (mins < 60) tr("+${mins}분", "+${mins}m") else tr("+${mins / 60}시간", "+${mins / 60}h"),
                                                    fontSize = 11.sp
                                                )
                                            },
                                            colors = SuggestionChipDefaults.suggestionChipColors(
                                                containerColor = if (offsetMinutes == mins) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    } else if (delayMode == DelayMode.ABSOLUTE_TIME) {
                        // 시간 기준 미루기 (지정 시각 모드)
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (keepIntervalOption) tr("가장 빠른 예약 기준 간격 유지하여 미루기", "Shift while preserving intervals from earliest") else tr("지정 시각으로 선택 예약 일괄 변경", "Set all selected schedules to this exact time"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // AM / PM 선택
                                    Column {
                                        FilterChip(
                                            selected = isAm,
                                            onClick = { isAm = true },
                                            label = { Text(tr("오전", "AM"), fontWeight = FontWeight.Bold) }
                                        )
                                        FilterChip(
                                            selected = !isAm,
                                            onClick = { isAm = false },
                                            label = { Text(tr("오후", "PM"), fontWeight = FontWeight.Bold) }
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(4.dp))

                                    // 시간 입력 박스
                                    Box(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .height(72.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                            .clickable {
                                                activeNumericField = DelayNumericField.Hour
                                                hourTextFieldValue = hourTextFieldValue.selectAll()
                                                hourFocusRequester.requestFocus()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicTextField(
                                            value = hourTextFieldValue,
                                            onValueChange = { tfv ->
                                                val digits = digitsOnly(tfv.text, 2)

                                                if (digits.isEmpty()) {
                                                    selectedHour12 = 12
                                                    hourTextFieldValue = TextFieldValue("", selection = TextRange(0))
                                                    return@BasicTextField
                                                }

                                                when (digits) {
                                                    "0" -> {
                                                        selectedHour12 = 0
                                                        hourTextFieldValue = TextFieldValue("0", selection = TextRange(1))
                                                        return@BasicTextField
                                                    }

                                                    "00", "24" -> {
                                                        isAm = true
                                                        selectedHour12 = 12
                                                    }

                                                    else -> {
                                                        val value = digits.toIntOrNull() ?: return@BasicTextField

                                                        when {
                                                            value in 1..12 -> {
                                                                selectedHour12 = value
                                                            }
                                                            value in 13..23 -> {
                                                                isAm = false
                                                                selectedHour12 = value - 12
                                                            }
                                                            else -> return@BasicTextField
                                                        }
                                                    }
                                                }

                                                val displayText = selectedHour12.toString()
                                                hourTextFieldValue = TextFieldValue(
                                                    text = displayText,
                                                    selection = TextRange(displayText.length)
                                                )

                                                if (digits.length == 2) {
                                                    activeNumericField = DelayNumericField.Minute
                                                    minuteTextFieldValue = minuteTextFieldValue.selectAll()
                                                    minuteFocusRequester.requestFocus()
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(hourFocusRequester)
                                                .onFocusChanged { state ->
                                                    if (state.isFocused) {
                                                        activeNumericField = DelayNumericField.Hour
                                                        hourTextFieldValue = hourTextFieldValue.selectAll()
                                                    } else if (activeNumericField == DelayNumericField.Hour) {
                                                        activeNumericField = null
                                                        if (hourTextFieldValue.text.isBlank() || hourTextFieldValue.text == "0") {
                                                            isAm = true
                                                            selectedHour12 = 12
                                                            hourTextFieldValue = TextFieldValue("12", selection = TextRange(2))
                                                        }
                                                    }
                                                },
                                            textStyle = TextStyle(
                                                fontSize = 38.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                textAlign = TextAlign.Center
                                            ),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Number,
                                                imeAction = ImeAction.Next
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onNext = {
                                                    activeNumericField = DelayNumericField.Minute
                                                    minuteTextFieldValue = minuteTextFieldValue.selectAll()
                                                    minuteFocusRequester.requestFocus()
                                                }
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                                        )
                                    }

                                    Text(":", fontSize = 32.sp, fontWeight = FontWeight.Bold)

                                    // 분 입력 박스
                                    Box(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .height(72.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surface)
                                            .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                            .clickable {
                                                activeNumericField = DelayNumericField.Minute
                                                minuteTextFieldValue = minuteTextFieldValue.selectAll()
                                                minuteFocusRequester.requestFocus()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicTextField(
                                            value = minuteTextFieldValue,
                                            onValueChange = { tfv ->
                                                val digits = digitsOnly(tfv.text, 2)

                                                if (digits.isEmpty()) {
                                                    selectedMinute = 0
                                                    minuteTextFieldValue = TextFieldValue("", selection = TextRange(0))
                                                    return@BasicTextField
                                                }

                                                val parsed = digits.toIntOrNull()?.coerceIn(0, 59) ?: 0
                                                selectedMinute = parsed

                                                val displayText = digits
                                                minuteTextFieldValue = TextFieldValue(
                                                    text = displayText,
                                                    selection = TextRange(displayText.length)
                                                )

                                                if (digits.length == 2) {
                                                    focusManager.clearFocus()
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(minuteFocusRequester)
                                                .onFocusChanged { state ->
                                                    if (state.isFocused) {
                                                        activeNumericField = DelayNumericField.Minute
                                                        minuteTextFieldValue = minuteTextFieldValue.selectAll()
                                                    } else if (activeNumericField == DelayNumericField.Minute) {
                                                        activeNumericField = null
                                                        val formatted = selectedMinute.coerceIn(0, 59).toString().padStart(2, '0')
                                                        minuteTextFieldValue = TextFieldValue(
                                                            text = formatted,
                                                            selection = TextRange(formatted.length)
                                                        )
                                                    }
                                                },
                                            textStyle = TextStyle(
                                                fontSize = 38.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                textAlign = TextAlign.Center
                                            ),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Number,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = { focusManager.clearFocus() }
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // 시간 분 조정 버튼들
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            selectedHour12 = if (selectedHour12 >= 12) 1 else selectedHour12 + 1
                                            val t = selectedHour12.toString()
                                            hourTextFieldValue = TextFieldValue(text = t, selection = TextRange(t.length))
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(tr("+1시간", "+1h"), fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            selectedMinute = (selectedMinute + 10) % 60
                                            val formatted = selectedMinute.toString().padStart(2, '0')
                                            minuteTextFieldValue = TextFieldValue(text = formatted, selection = TextRange(formatted.length))
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(tr("+10분", "+10m"), fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            selectedMinute = (selectedMinute + 30) % 60
                                            val formatted = selectedMinute.toString().padStart(2, '0')
                                            minuteTextFieldValue = TextFieldValue(text = formatted, selection = TextRange(formatted.length))
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text(tr("+30분", "+30m"), fontSize = 12.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (keepIntervalOption) tr("예약 간격 유지 (기본)", "Preserve Intervals (Default)") else tr("동일 시각으로 변경", "Set Same Time"),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (keepIntervalOption) {
                                                    tr("가장 빠른 예약과의 차이만큼 선택 예약 전체 이동", "Shift all selected schedules relative to the earliest one")
                                                } else {
                                                    tr("선택한 모든 예약을 동일한 시각으로 변경", "Move all selected schedules to the exact same time")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Switch(
                                            checked = keepIntervalOption,
                                            onCheckedChange = { checked ->
                                                keepIntervalOption = checked
                                                sharedPrefs.edit().putBoolean("delay_absolute_keep_interval", checked).apply()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val toastRelNow = tr(
                "현재 시각 기준 +${offsetMinutes}분 뒤로 ${count}개 예약이 미루어졌습니다.",
                "Delayed $count schedules by +${offsetMinutes}m from now."
            )
            val toastRelEach = tr(
                "각 예약 시각 기준 +${offsetMinutes}분 뒤로 ${count}개 예약이 미루어졌습니다.",
                "Delayed $count schedules by +${offsetMinutes}m each."
            )
            val toastAbsKeep = tr(
                "${count}개 예약 간격을 유지하여 시각이 미루어졌습니다.",
                "Shifted $count schedules while keeping intervals."
            )
            val toastAbsSame = tr(
                "${count}개 예약 시각이 동일하게 변경되었습니다.",
                "Updated $count schedules to the same time."
            )
            Button(
                onClick = {
                    val final24Hour = if (delayMode == DelayMode.ABSOLUTE_TIME) {
                        hour24From12(selectedHour12, isAm)
                    } else currentHour

                    val finalMinute = selectedMinute.coerceIn(0, 59)

                    onApplyDelay(delayMode, offsetMinutes, final24Hour, finalMinute)

                    val toastMsg = when (delayMode) {
                        DelayMode.RELATIVE_CURRENT_TIME -> toastRelNow
                        DelayMode.RELATIVE_ALARM_TIME -> toastRelEach
                        DelayMode.ABSOLUTE_TIME -> if (keepIntervalOption) toastAbsKeep else toastAbsSame
                    }
                    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = tr("${count}개 예약 일괄 미루기", "Delay $count Schedules"),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("취소", "Cancel"))
            }
        }
    )
}
