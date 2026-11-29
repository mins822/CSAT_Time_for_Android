package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alarm.AlarmExecutionService
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivePlaybackDialog(
    title: String,
    soundTitle: String,
    isSnoozing: Boolean = false,
    snoozeEndTime: Long = 0L,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isKorean = isKoreanLocale()
    var remainingSnoozeText by remember(isKorean) {
        mutableStateOf(if (isKorean) "계산 중..." else "Calculating...")
    }

    if (isSnoozing) {
        LaunchedEffect(snoozeEndTime, isKorean) {
            while (true) {
                val remaining = (snoozeEndTime - System.currentTimeMillis()).coerceAtLeast(0L)
                if (remaining <= 0) {
                    remainingSnoozeText = if (isKorean) "곧 다시 울림" else "Ringing again soon"
                    break
                }
                val totalSeconds = remaining / 1000
                val hours = totalSeconds / 3600
                val minutes = (totalSeconds % 3600) / 60
                val seconds = totalSeconds % 60
                
                remainingSnoozeText = if (isKorean) {
                    when {
                        hours > 0 -> String.format("%d시간 %d분 %d초 남음", hours, minutes, seconds)
                        minutes > 0 -> String.format("%d분 %d초 남음", minutes, seconds)
                        else -> String.format("%d초 남음", seconds)
                    }
                } else {
                    when {
                        hours > 0 -> String.format("%dh %dm %ds left", hours, minutes, seconds)
                        minutes > 0 -> String.format("%dm %ds left", minutes, seconds)
                        else -> String.format("%ds left", seconds)
                    }
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    // Subtle pulsing animation for active playback badge
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    BasicAlertDialog(
        onDismissRequest = onDismiss, // Allows touching outside or hitting Back to close
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Row with Close Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = tr("닫기", "Close"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Pulsing Icon Header
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(
                            if (isSnoozing) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSnoozing) Icons.Default.Snooze else Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = if (isSnoozing) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Status Badge & Title
                Text(
                    text = if (isSnoozing) tr("예약 미루기(Snooze) 중", "Snoozing") else tr("사운드 예약 울림 중", "Sound Alarm Ringing"),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSnoozing) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = localizeCsat(title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Detail Card: Countdown or Sound Info
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSnoozing) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isSnoozing) {
                            Text(
                                text = tr("다시 울림까지", "Ringing again in"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = remainingSnoozeText,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 22.sp
                                ),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Text(
                                text = tr("재생 중인 음원", "Now Playing"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = localizeCsat(soundTitle),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Action Buttons Section
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Stop / Cancel Alarm Button (Primary Action)
                    val stopActionLabel = if (isSnoozing) tr("예약 취소", "Cancel Snooze") else tr("소리 끄기", "Stop Sound")
                    val snooze5Label = tr("5분 미루기", "Snooze 5m")
                    val snooze10Label = tr("10분 미루기", "Snooze 10m")

                    Button(
                        onClick = {
                            val stopIntent = Intent(context, AlarmExecutionService::class.java).apply {
                                action = AlarmExecutionService.ACTION_STOP
                            }
                            context.startService(stopIntent)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("active_alarm_stop_button")
                            .semantics {
                                contentDescription = stopActionLabel
                            },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stopActionLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    // Snooze Options if currently playing
                    if (!isSnoozing) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val snoozeIntent = Intent(context, AlarmExecutionService::class.java).apply {
                                        action = AlarmExecutionService.ACTION_SNOOZE_5
                                    }
                                    context.startService(snoozeIntent)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("active_alarm_snooze_5_button")
                                    .semantics {
                                        contentDescription = snooze5Label
                                    },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(snooze5Label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                            }

                            FilledTonalButton(
                                onClick = {
                                    val snoozeIntent = Intent(context, AlarmExecutionService::class.java).apply {
                                        action = AlarmExecutionService.ACTION_SNOOZE_10
                                    }
                                    context.startService(snoozeIntent)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("active_alarm_snooze_10_button")
                                    .semantics {
                                        contentDescription = snooze10Label
                                    },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(snooze10Label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }

                    // Close / Dismiss Dialog Button (Allows user to use app while snooze continues)
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = tr("닫기 (앱 화면으로)", "Close (Return to App)"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
