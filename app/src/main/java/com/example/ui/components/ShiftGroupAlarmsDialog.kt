package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SoundGroup
import com.example.utils.localizeCsat
import com.example.utils.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiftGroupAlarmsDialog(
    group: SoundGroup,
    onApplyShift: (offsetMinutes: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var hourOffset by remember { mutableStateOf(0) }
    var minuteOffset by remember { mutableStateOf(10) } // Default 10 minutes offset

    var hourTextFieldValue by remember {
        val t = "0"
        mutableStateOf(TextFieldValue(text = t, selection = TextRange(t.length)))
    }
    var minuteTextFieldValue by remember {
        val t = "10"
        mutableStateOf(TextFieldValue(text = t, selection = TextRange(t.length)))
    }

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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("'${group.name}' 전체 시간 일괄 조정", "Shift All Times in '${localizeCsat(group.name)}'"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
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
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = tr("이 그룹 내 모든 예약 시간을 미루거나 당깁니다.", "Delay or pull forward every schedule in this group."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    // Time Selector matching existing alarm time setting UI exactly
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = tr("조정할 시간 입력", "Enter Time Offset"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                // Hour Big Display Box
                                Box(
                                    modifier = Modifier
                                        .width(100.dp)
                                        .height(72.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                        .clickable { hourFocusRequester.requestFocus() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicTextField(
                                        value = hourTextFieldValue,
                                        onValueChange = { tfv ->
                                            val clean = tfv.text.filter { it.isDigit() }.take(2)
                                            if (clean.isEmpty()) {
                                                hourTextFieldValue = tfv.copy(text = "")
                                                hourOffset = 0
                                            } else {
                                                val valInt = clean.toIntOrNull() ?: 0
                                                if (valInt > 23) {
                                                    hourTextFieldValue = tfv.copy(text = "23", selection = TextRange(2))
                                                    hourOffset = 23
                                                    minuteFocusRequester.requestFocus()
                                                } else {
                                                    hourTextFieldValue = tfv.copy(text = clean, selection = TextRange(clean.length))
                                                    hourOffset = valInt
                                                    if (clean.length == 2 || valInt in 3..9) {
                                                        minuteFocusRequester.requestFocus()
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .focusRequester(hourFocusRequester)
                                            .onFocusChanged { focusState ->
                                                if (focusState.isFocused) {
                                                    hourTextFieldValue = hourTextFieldValue.copy(
                                                        selection = TextRange(0, hourTextFieldValue.text.length)
                                                    )
                                                } else {
                                                    if (hourTextFieldValue.text.isEmpty()) {
                                                        hourOffset = 0
                                                        hourTextFieldValue = TextFieldValue("0", selection = TextRange(1))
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
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                                    )
                                }

                                Text(
                                    text = " : ",
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )

                                // Minute Big Display Box
                                Box(
                                    modifier = Modifier
                                        .width(100.dp)
                                        .height(72.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                        .clickable { minuteFocusRequester.requestFocus() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicTextField(
                                        value = minuteTextFieldValue,
                                        onValueChange = { tfv ->
                                            val clean = tfv.text.filter { it.isDigit() }.take(2)
                                            if (clean.isEmpty()) {
                                                minuteTextFieldValue = tfv.copy(text = "")
                                                minuteOffset = 0
                                            } else {
                                                val valInt = clean.toIntOrNull() ?: 0
                                                if (valInt > 59) {
                                                    minuteTextFieldValue = tfv.copy(text = "59", selection = TextRange(2))
                                                    minuteOffset = 59
                                                } else {
                                                    minuteTextFieldValue = tfv.copy(text = clean, selection = TextRange(clean.length))
                                                    minuteOffset = valInt
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .focusRequester(minuteFocusRequester)
                                            .onFocusChanged { focusState ->
                                                if (focusState.isFocused) {
                                                    minuteTextFieldValue = minuteTextFieldValue.copy(
                                                        selection = TextRange(0, minuteTextFieldValue.text.length)
                                                    )
                                                } else {
                                                    if (minuteTextFieldValue.text.isEmpty()) {
                                                        minuteOffset = 0
                                                        minuteTextFieldValue = TextFieldValue("00", selection = TextRange(2))
                                                    } else if (minuteTextFieldValue.text.length == 1) {
                                                        val formatted = String.format("%02d", minuteOffset)
                                                        minuteTextFieldValue = TextFieldValue(formatted, selection = TextRange(formatted.length))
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
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr("시간", "Hours"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(100.dp),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.width(22.dp))
                                Text(
                                    text = tr("분", "Minutes"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(100.dp),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val totalMinutes = hourOffset * 60 + minuteOffset
                        if (totalMinutes > 0) {
                            onApplyShift(-totalMinutes) // 당기기 (-)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Text(tr("당기기 (-)", "Earlier (-)"), fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val totalMinutes = hourOffset * 60 + minuteOffset
                        if (totalMinutes > 0) {
                            onApplyShift(totalMinutes) // 미루기 (+)
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(tr("미루기 (+)", "Delay (+)"), fontWeight = FontWeight.Bold)
                }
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
