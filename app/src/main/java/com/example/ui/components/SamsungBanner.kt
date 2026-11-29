package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.SamsungPurpleLight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SamsungBanner(
    nextAlarmText: String,
    modifier: Modifier = Modifier
) {
    val isKorean = isKoreanLocale()
    val currentDateStr = if (isKorean) {
        SimpleDateFormat("M월 d일(E) a h:mm", Locale.KOREAN).format(Date())
    } else {
        SimpleDateFormat("MMM d (EEE) h:mm a", Locale.US).format(Date())
    }

    val isAlarmActive = nextAlarmText != "켜진 사운드 알람이 없습니다" &&
        nextAlarmText != "켜진 예약이 없습니다" &&
        nextAlarmText != "No active schedules" &&
        nextAlarmText != "No active sound alarms"
    val headerLabelText = if (isAlarmActive) {
        tr("다음 지정 사운드 재생 • $currentDateStr", "Next Scheduled Playback • $currentDateStr")
    } else {
        tr("예약 및 그룹 비활성화 상태", "Schedules & Groups Inactive")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Expressive Header using device default system font
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = headerLabelText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Text(
            text = nextAlarmText,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Default,
                letterSpacing = 0.2.sp,
                lineHeight = 30.sp
            ),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
