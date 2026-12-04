package com.example.ui.components

import android.app.DatePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.billing.PremiumBillingManager
import com.example.billing.PremiumFeatureArea
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.utils.tr
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditGroupDialog(
    group: SoundGroup?,
    groupSchedules: List<SoundSchedule>,
    onSave: (SoundGroup, List<SoundSchedule>) -> Unit,
    onDelete: (SoundGroup) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(group?.name ?: "") }
    var selectedColorHex by remember { mutableStateOf(group?.colorHex ?: "#4A4A4A") }
    var showGroupCountdown by remember { mutableStateOf(group?.showGroupCountdown ?: false) }
    var cardDisplayMode by remember { mutableStateOf(group?.cardDisplayMode ?: "PROGRESS_RING") }
    var targetDate by remember { mutableStateOf(group?.targetDate ?: "") }
    var dDayTitle by remember { mutableStateOf(group?.dDayTitle ?: "D-Day") }
    var categoryIcon by remember { mutableStateOf(group?.categoryIcon ?: "BELL") }

    val presetColors = listOf(
        "#1A1A1A", "#383838", "#585858", "#787878", "#9E9E9E", "#C8C8C8"
    )

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val displayOptions = listOf(
        "PROGRESS_RING" to tr("프로그래스 링", "Progress Ring"),
        "D_DAY" to tr("D-Day 카운트다운", "D-Day Countdown"),
        "TIME_RANGE" to tr("그룹 시간 범위", "Time Range"),
        "CATEGORY_ICON" to tr("카테고리 아이콘", "Category Icon"),
        "NEXT_ALARM" to tr("다음 예약 브리핑", "Next Schedule Brief")
    )

    val categoryIcons = listOf(
        "BELL" to (tr("일반", "General") to Icons.Default.Notifications),
        "STUDY" to (tr("공부/수험", "Study/Exam") to Icons.Default.School),
        "WORKOUT" to (tr("운동/헬스", "Workout") to Icons.Default.FitnessCenter),
        "MEDICINE" to (tr("약 복용", "Medicine") to Icons.Default.Medication),
        "WAKEUP" to (tr("기상/모닝", "Wake-up") to Icons.Default.WbSunny),
        "WORK" to (tr("업무/회사", "Work") to Icons.Default.Work),
        "REST" to (tr("휴식/차", "Rest/Break") to Icons.Default.Coffee),
        "READING" to (tr("독서/학습", "Reading") to Icons.Default.MenuBook)
    )

    val dDayPresets = listOf(
        tr("수능", "CSAT"),
        tr("시험", "Exam"),
        tr("기념일", "Anniversary"),
        tr("목표일", "Goal Day"),
        "D-Day"
    )

    // Date picker dialog helper
    val showDatePicker = {
        val cal = Calendar.getInstance()
        if (targetDate.isNotBlank()) {
            try {
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val d = sdf.parse(targetDate)
                if (d != null) cal.time = d
            } catch (e: Exception) {}
        }
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                targetDate = String.format(Locale.getDefault(), "%04d-%02d-%02d", year, month + 1, dayOfMonth)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (group == null) tr("새 그룹 생성", "Create Group") else tr("그룹 수정", "Edit Group"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        })
                    },
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Group Name Input
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("그룹 이름 (예: 등교, 공부시간, 휴식)", "Group Name (e.g., Study, Exam, Rest)")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                )

                // Group Card Display Mode Selection (Chip / Pill Options)
                Column {
                    Text(
                        text = tr("그룹 카드 표시 옵션 (상단 영역)", "Group Card Display Option (Top)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(displayOptions) { (modeKey, modeLabel) ->
                            val isSelected = cardDisplayMode == modeKey
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                        cardDisplayMode = modeKey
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
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                // Sub-settings for Display Modes
                when (cardDisplayMode) {
                    "D_DAY" -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = tr("D-Day 설정", "D-Day Settings"),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedTextField(
                                    value = dDayTitle,
                                    onValueChange = { dDayTitle = it },
                                    label = { Text(tr("D-Day 목표 이름 (예: 수능, 자격증 시험)", "D-Day Title (e.g., CSAT, Final Exam)")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                                    )
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(dDayPresets) { preset ->
                                        SuggestionChip(
                                            onClick = { dDayTitle = preset },
                                            label = { Text(preset, fontSize = 12.sp) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(tr("목표 날짜", "Target Date"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = if (targetDate.isNotBlank()) targetDate else tr("날짜를 선택하세요", "Select a date"),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                showDatePicker()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
                                    ) {
                                        Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(tr("날짜 선택", "Pick Date"))
                                    }
                                }
                            }
                        }
                    }
                    "CATEGORY_ICON" -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = tr("카테고리 아이콘 선택", "Select Category Icon"),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    items(categoryIcons) { (iconKey, iconPair) ->
                                        val (label, iconVec) = iconPair
                                        val isSelected = categoryIcon == iconKey
                                        Surface(
                                            onClick = {
                                                PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                                    categoryIcon = iconKey
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            )
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = iconVec,
                                                    contentDescription = label,
                                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = label,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "TIME_RANGE" -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr(
                                        "그룹 내 예약들의 시작 시간과 종료 시간 범위를 카드 상단에 시각화하여 보여줍니다.",
                                        "Displays the earliest-to-latest schedule time span on the group card."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    "NEXT_ALARM" -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr(
                                        "그룹 내에서 현재 시각 기준 가장 먼저 울릴 다음 예약 시간과 잔여 시간을 강조하여 보여줍니다.",
                                        "Highlights the next upcoming schedule time and countdown in this group."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    else -> {
                        // PROGRESS_RING
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.DonutLarge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr(
                                        "그룹에 등록된 전체 예약 중 현재 켜져 있는 예약의 비율과 개수를 원형 프로그래스 링으로 표시합니다.",
                                        "Shows the ratio and count of active schedules in this group as a progress ring."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Theme Color Selection
                Column {
                    Text(tr("그룹 테마 색상", "Group Theme Color"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            val isDynamic = selectedColorHex == "DYNAMIC"
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .border(2.dp, if (isDynamic) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                    .clickable {
                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                            selectedColorHex = "DYNAMIC"
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = tr("동적 색상", "Dynamic color"),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        items(presetColors) { colorHex ->
                            val color = try { Color(android.graphics.Color.parseColor(colorHex)) } catch (e: Exception) { MaterialTheme.colorScheme.primary }
                            val isSelected = selectedColorHex == colorHex
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .clickable {
                                        PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                            selectedColorHex = colorHex
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                }
                            }
                        }
                    }
                }

                // Next Alarm Countdown Switch
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("다음 예약 연계 프로그래스 바", "Chained Schedule Progress Bar"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "그룹 내 이전 예약이 끝난 뒤 다음 예약까지 남은 시간과 진행률을 알림 프로그래스 바로 표시합니다.",
                                    "Shows remaining time and progress to the next schedule in this group via notification bar."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = showGroupCountdown,
                            onCheckedChange = { checked ->
                                if (!checked) {
                                    showGroupCountdown = false
                                } else {
                                    PremiumBillingManager.requirePremium(PremiumFeatureArea.ADVANCED_SCHEDULE_GROUP) {
                                        showGroupCountdown = true
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val newGroup = SoundGroup(
                            id = group?.id ?: 0L,
                            name = name.trim(),
                            isEnabled = group?.isEnabled ?: true,
                            colorHex = selectedColorHex,
                            showGroupCountdown = showGroupCountdown,
                            imageUri = null,
                            cardDisplayMode = cardDisplayMode,
                            targetDate = targetDate.takeIf { it.isNotBlank() },
                            dDayTitle = dDayTitle.takeIf { it.isNotBlank() },
                            categoryIcon = categoryIcon
                        )
                        onSave(newGroup, emptyList())
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(tr("저장", "Save"))
            }
        },
        dismissButton = {
            Row {
                if (group != null) {
                    IconButton(onClick = {
                        onDelete(group)
                        onDismiss()
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = tr("삭제", "Delete"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(tr("취소", "Cancel"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp)
    )
}
