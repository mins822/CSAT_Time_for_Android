package com.example.ui.components

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.testTag
import com.example.alarm.AlarmExecutionService
import com.example.alarm.DelayedPromotionVerdict
import com.example.alarm.DeviceSystemProfile
import com.example.alarm.LiveUpdateLogcatInspector
import com.example.alarm.LiveUpdateSettingsLauncher
import com.example.alarm.SamsungLiveUpdateGuide
import com.example.alarm.SamsungNowBarLogcatBridge
import com.example.utils.tr

/**
 * Android 16 & 17 실시간 알림(Live Activity / Live Update) 및 핵심 권한 런타임 진단 데이터 모델
 */
data class LiveActivityDiagnosticState(
    val hasPostNotifications: Boolean,
    val hasFullScreenIntent: Boolean,
    val hasPromotedNotificationPermission: Boolean,
    val canPostPromotedNotifications: Boolean,
    val isLiveNotificationEnabledInApp: Boolean,
    val isChannelImportanceValid: Boolean,
    val isAndroid16OrHigher: Boolean,
    val isAndroid17OrHigher: Boolean,
    val supportsPromotion: Boolean = false,
    val hasExactAlarmPermission: Boolean,
    val isActiveNotificationPromoted: Boolean = false,
    val readinessIssues: List<String> = emptyList(),
    val deviceProfile: DeviceSystemProfile? = null,
    val samsungTier: SamsungLiveUpdateGuide.Tier = SamsungLiveUpdateGuide.Tier.NOT_SAMSUNG,
    val delayedVerdict: DelayedPromotionVerdict? = null,
    val showSamsungDevOptionGuide: Boolean = false,
    val developerOptionsEnabled: Boolean? = null,
    val checkTimestamp: Long = System.currentTimeMillis()
) {
    val isAllCriticalGranted: Boolean
        get() = hasPostNotifications && hasFullScreenIntent && isLiveNotificationEnabledInApp
}

/**
 * 런타임 권한 및 라이브 액티비티 구성 상태 검사 유틸리티
 */
fun checkLiveActivityDiagnostics(
    context: Context,
    isLiveNotificationEnabledInApp: Boolean
): LiveActivityDiagnosticState {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val am = context.getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager

    // 1. POST_NOTIFICATIONS 검사
    val hasPostNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    // 2. USE_FULL_SCREEN_INTENT 검사
    val hasFullScreenIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        nm?.canUseFullScreenIntent() == true
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.USE_FULL_SCREEN_INTENT
        ) == PackageManager.PERMISSION_GRANTED
    }

    // 3. POST_PROMOTED_NOTIFICATIONS (Android 16 API 36.0/36.1 통일 및 37+) 검사
    val isAndroid16 = Build.VERSION.SDK_INT >= 36
    val isAndroid17 = Build.VERSION.SDK_INT >= 37
    val supportsPromotion = com.example.alarm.LiveUpdateSupport.canRequestPromotion
    val hasPromotedPermission = if (supportsPromotion) {
        ContextCompat.checkSelfPermission(
            context,
            "android.permission.POST_PROMOTED_NOTIFICATIONS"
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true // 승격 미지원 OS (Android 15 이하)에서는 무관
    }

    // 4. canPostPromotedNotifications (시스템 설정 상 실시간 알림 허용 여부)
    val canPostPromoted = com.example.alarm.LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)

    // 5. 알림 채널 검사 (Android 16: IMPORTANCE_LOW 이상 허용, IMPORTANCE_MIN/NONE 불가)
    val isChannelValid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
        val alarmChannel = nm.getNotificationChannel(AlarmExecutionService.CHANNEL_ID)
        val timerChannel = nm.getNotificationChannel(com.example.alarm.TimerWakeLockService.CHANNEL_ID)
        val alarmOk = alarmChannel == null || alarmChannel.importance >= NotificationManager.IMPORTANCE_LOW
        val timerOk = timerChannel == null || timerChannel.importance >= NotificationManager.IMPORTANCE_LOW
        alarmOk && timerOk
    } else {
        true
    }

    // 5-1. 실제 활성 알림의 FLAG_PROMOTED_ONGOING 승격 완료 여부 확인
    val isActivePromoted = if (supportsPromotion && nm != null) {
        runCatching {
            com.example.alarm.TimerWakeLockService.isCurrentlyPromotedOngoing(context) ||
                nm.activeNotifications.any { sbn ->
                    com.example.alarm.LiveUpdateSupport.isPromotedOngoingFlagSet(sbn.notification)
                }
        }.getOrDefault(false)
    } else {
        false
    }

    // 6. 정확한 알람(SCHEDULE_EXACT_ALARM) 권한 검사 (Android 17 백그라운드 오디오 하드닝 요건)
    val hasExactAlarm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am != null) {
        am.canScheduleExactAlarms()
    } else {
        true
    }

    // 7. AOSP 11개 항목 통합 자가 진단 (verifyLiveUpdateReadiness)
    val probeNotif = runCatching {
        com.example.alarm.TimerWakeLockService.lastVerifiedTimerNotification
            ?: AlarmExecutionService.lastVerifiedNotification
            ?: AlarmExecutionService.buildDiagnosticProbeNotification(context)
    }.getOrNull()
    val readinessIssues = try {
        val targetNotif = probeNotif ?: AlarmExecutionService.buildDiagnosticProbeNotification(context)
        val probeChannelId = if (com.example.alarm.TimerWakeLockService.lastVerifiedTimerNotification != null) {
            com.example.alarm.TimerWakeLockService.CHANNEL_ID
        } else {
            AlarmExecutionService.CHANNEL_ID
        }
        AlarmExecutionService.verifyLiveUpdateReadiness(context, targetNotif, probeChannelId)
    } catch (t: Throwable) {
        listOf(context.tr("자가 진단 실행 중 예외 발생: ${t.message}", "Diagnostic check exception: ${t.message}"))
    }

    // 8. Samsung One UI Now Bar 정책 및 지연 재확인(T+1.5s) 결과 판정
    val deviceProfile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(context)
    val samsungTier = SamsungLiveUpdateGuide.tierOf(deviceProfile)
    val delayedVerdict = SamsungLiveUpdateGuide.getDelayedVerdict()
    val probeHasPromotable = if (Build.VERSION.SDK_INT >= 36 && probeNotif != null) {
        com.example.alarm.LiveUpdateSupport.hasPromotableCharacteristicsSafely(probeNotif)
    } else {
        false
    }
    val hasPromotableChars = delayedVerdict?.hasPromotableCharacteristics ?: probeHasPromotable
    val delayedFlagPromoted = delayedVerdict?.delayedFlagPromoted ?: false
    val canPostPromotedForGuide: Boolean? = if (supportsPromotion) {
        delayedVerdict?.canPostPromoted ?: canPostPromoted
    } else {
        null
    }
    val showSamsungDevOptionGuide = SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
        tier = samsungTier,
        hasPromotableCharacteristics = hasPromotableChars,
        canPostPromoted = canPostPromotedForGuide,
        delayedFlagPromoted = delayedFlagPromoted
    )
    val devOptionsEnabled = if (samsungTier != SamsungLiveUpdateGuide.Tier.NOT_SAMSUNG) {
        delayedVerdict?.developerOptionsEnabled
            ?: SamsungNowBarLogcatBridge.isDeveloperOptionsEnabled(context)
    } else {
        null
    }
    val effectiveActivePromoted = when {
        delayedVerdict != null && delayedVerdict.activeFound -> delayedVerdict.delayedFlagPromoted
        else -> isActivePromoted
    }

    return LiveActivityDiagnosticState(
        hasPostNotifications = hasPostNotifications,
        hasFullScreenIntent = hasFullScreenIntent,
        hasPromotedNotificationPermission = hasPromotedPermission,
        canPostPromotedNotifications = canPostPromoted,
        isLiveNotificationEnabledInApp = isLiveNotificationEnabledInApp,
        isChannelImportanceValid = isChannelValid,
        isAndroid16OrHigher = isAndroid16,
        isAndroid17OrHigher = isAndroid17,
        supportsPromotion = supportsPromotion,
        hasExactAlarmPermission = hasExactAlarm,
        isActiveNotificationPromoted = effectiveActivePromoted,
        readinessIssues = readinessIssues,
        deviceProfile = deviceProfile,
        samsungTier = samsungTier,
        delayedVerdict = delayedVerdict,
        showSamsungDevOptionGuide = showSamsungDevOptionGuide,
        developerOptionsEnabled = devOptionsEnabled
    )
}

/**
 * 라이브 액티비티 구성 및 핵심 권한 런타임 진단 대화상자
 */
@Composable
fun LiveActivityDiagnosticDialog(
    isLiveNotificationEnabledInApp: Boolean,
    onToggleLiveNotificationInApp: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var diagnosticState by remember {
        mutableStateOf(checkLiveActivityDiagnostics(context, isLiveNotificationEnabledInApp))
    }

    val requestNotificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        diagnosticState = checkLiveActivityDiagnostics(context, isLiveNotificationEnabledInApp)
        val msg = if (isGranted) {
            context.tr("알림 권한이 허용되었습니다.", "Notification permission granted.")
        } else {
            context.tr("알림 권한이 거부되었습니다.", "Notification permission denied.")
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    // 실시간 상태 갱신 함수
    val refreshDiagnostics = {
        diagnosticState = checkLiveActivityDiagnostics(context, isLiveNotificationEnabledInApp)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (diagnosticState.isAllCriticalGranted) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (diagnosticState.isAllCriticalGranted) {
                                        Icons.Default.CheckCircle
                                    } else {
                                        Icons.Default.Warning
                                    },
                                    contentDescription = null,
                                    tint = if (diagnosticState.isAllCriticalGranted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = tr("실시간 알림(Live Activity) 진단", "Live Activity Diagnostics"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("핵심 런타임 권한 및 구성 상태 검사", "Runtime permissions & configuration check"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = refreshDiagnostics) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = tr("새로고침", "Refresh"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable Diagnostic Items
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Summary Banner
                    DiagnosticSummaryBanner(state = diagnosticState)

                    // 1. POST_NOTIFICATIONS Item
                    DiagnosticItemCard(
                        title = tr("알림 표시 권한 (POST_NOTIFICATIONS)", "Notifications Permission (POST_NOTIFICATIONS)"),
                        description = tr(
                            "상태바, 알림창, 헤드업 알림을 띄우기 위한 Android 13+ 필수 권한입니다.",
                            "Required on Android 13+ to display status bar, shade, and heads-up notifications."
                        ),
                        isGranted = diagnosticState.hasPostNotifications,
                        statusText = if (diagnosticState.hasPostNotifications) tr("허용됨 (정상)", "Granted (OK)") else tr("미허용 (알림 차단)", "Denied (Blocked)"),
                        actionLabel = if (!diagnosticState.hasPostNotifications) tr("권한 요청 / 설정", "Request / Settings") else null,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                context.startActivity(intent)
                            }
                        }
                    )

                    // 2. USE_FULL_SCREEN_INTENT Item
                    DiagnosticItemCard(
                        title = tr("전체화면 인텐트 권한 (USE_FULL_SCREEN_INTENT)", "Full-Screen Intent (USE_FULL_SCREEN_INTENT)"),
                        description = tr(
                            "화면이 잠겨 있거나 꺼진 상태에서 실시간 전체화면 알람 및 헤드업 알림을 띄우기 위한 Android 14+ 핵심 권한입니다.",
                            "Required on Android 14+ to show full-screen and heads-up alerts while locked."
                        ),
                        isGranted = diagnosticState.hasFullScreenIntent,
                        statusText = if (diagnosticState.hasFullScreenIntent) tr("허용됨 (정상)", "Granted (OK)") else tr("제한됨 (전체화면 차단)", "Restricted (Blocked)"),
                        actionLabel = if (!diagnosticState.hasFullScreenIntent) tr("시스템 권한 설정", "Open Settings") else null,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                try {
                                    val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }
                            } else {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }
                        }
                    )

                    // 3. Android 16 & 17 실시간 승격 (POST_PROMOTED_NOTIFICATIONS / Live Update)
                    DiagnosticItemCard(
                        title = tr("Android 16 & 17 실시간 알림 승격 (Promoted Ongoing)", "Android 16 & 17 Live Update Promotion (Promoted Ongoing)"),
                        description = tr(
                            "상태 표시줄 칩(Status Bar Chip), AOD 및 잠금화면 실시간 위젯으로의 최상단 자동 승격 규격입니다.",
                            "Promotes ongoing timers/alarms to the status bar chip, AOD, and lock screen live widget."
                        ),
                        isGranted = diagnosticState.canPostPromotedNotifications || (!diagnosticState.supportsPromotion && diagnosticState.hasPostNotifications),
                        statusText = when {
                            diagnosticState.isActiveNotificationPromoted -> tr("실시간 승격 동작 중 (FLAG_PROMOTED)", "Live Promoted Active")
                            diagnosticState.canPostPromotedNotifications -> tr("시스템 승격 활성화됨 (최적)", "Promotion Active (Optimal)")
                            diagnosticState.supportsPromotion -> tr("시스템 대기 중 (알림 세부 설정 또는 OS 승인 필요)", "Pending (Allow in notification settings)")
                            diagnosticState.isAndroid16OrHigher -> tr("승격 미지원 OS (일반 알림으로 정상 동작)", "Promotion unsupported on OS (Normal notification)")
                            else -> tr("하위 호환 모드 (Android 15 이하 표준 헤드업 동작)", "Compatibility Mode (Android 15 or lower)")
                        },
                        actionLabel = if (diagnosticState.supportsPromotion && !diagnosticState.canPostPromotedNotifications) tr("승격 설정 열기", "Open Promotion Settings") else null,
                        onAction = {
                            val result = LiveUpdateSettingsLauncher.openWithResult(context)
                            if (result == LiveUpdateSettingsLauncher.LaunchTarget.APP_NOTIFICATION_SETTINGS &&
                                diagnosticState.supportsPromotion &&
                                diagnosticState.samsungTier != SamsungLiveUpdateGuide.Tier.NOT_SAMSUNG
                            ) {
                                Toast.makeText(
                                    context,
                                    SamsungLiveUpdateGuide.fallbackToastText(context),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )

                    // 3-1. Samsung One UI Now Bar / 개발자 옵션 안내 카드 (삼성 기기에서 표준 요건 충족 + 지연 재확인 미승격 시에만 표시)
                    if (diagnosticState.showSamsungDevOptionGuide) {
                        SamsungNowBarGuideCard(
                            state = diagnosticState,
                            onOpenDeveloperOptions = {
                                val opened = LiveUpdateSettingsLauncher.openDeveloperOptions(context)
                                if (!opened) {
                                    Toast.makeText(
                                        context,
                                        SamsungLiveUpdateGuide.devOptionsUnavailableToastText(context),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        )
                    }

                    // 4. AOSP Live Update 통합 자가 진단 (verifyLiveUpdateReadiness)
                    DiagnosticItemCard(
                        title = tr("AOSP Live Update 객체 자격 진단 (hasPromotableCharacteristics)", "AOSP Live Update Qualification (hasPromotableCharacteristics)"),
                        description = if (!diagnosticState.supportsPromotion) {
                            tr(
                                "현재 OS 버전(API ${Build.VERSION.SDK_INT})은 상태바 승격(Promoted Ongoing)을 지원하지 않아 일반 진행 알림으로 정상 동작합니다.",
                                "This OS version (API ${Build.VERSION.SDK_INT}) does not support status bar promotion; ongoing notifications work normally."
                            )
                        } else if (diagnosticState.readinessIssues.isEmpty()) {
                            tr(
                                "Ongoing, RequestPromotedOngoing, 금지 속성 배제, 액션<=3개, Chronometer+ShortCriticalText(<=7자), 채널 중요도 등 11개 AOSP 승격 요건을 모두 충족합니다.",
                                "Meets all 11 AOSP promotion requirements: Ongoing, RequestPromotedOngoing, <=3 actions, Chronometer + ShortCriticalText (<=7 chars), and channel importance."
                            )
                        } else {
                            tr("감지된 점검 항목:\n• ", "Detected issues:\n• ") + diagnosticState.readinessIssues.joinToString("\n• ")
                        },
                        isGranted = diagnosticState.readinessIssues.isEmpty() || !diagnosticState.supportsPromotion,
                        statusText = when {
                            !diagnosticState.supportsPromotion -> tr("해당 없음 (API ${Build.VERSION.SDK_INT})", "Not Applicable (API ${Build.VERSION.SDK_INT})")
                            diagnosticState.readinessIssues.isEmpty() -> tr("완벽 충족 (PASS)", "All Passed (PASS)")
                            else -> tr("${diagnosticState.readinessIssues.size}건 점검 필요", "${diagnosticState.readinessIssues.size} issue(s)")
                        }
                    )

                    // 5. Android 17 백그라운드 오디오 하드닝 및 정확한 알람(SCHEDULE_EXACT_ALARM)
                    DiagnosticItemCard(
                        title = tr("정확한 알람 및 백그라운드 오디오 권한", "Exact Alarm & Background Audio Permission"),
                        description = tr(
                            "Android 17의 백그라운드 오디오 하드닝(Audio Hardening) 정책을 준수하여 백그라운드 소리 재생을 보장합니다.",
                            "Ensures reliable background sound playback under Android 17 Audio Hardening policies."
                        ),
                        isGranted = diagnosticState.hasExactAlarmPermission,
                        statusText = if (diagnosticState.hasExactAlarmPermission) tr("정상 허용됨 (PASS)", "Granted (PASS)") else tr("권한 필요 (알람 지연 가능)", "Required (May delay alarms)"),
                        actionLabel = if (!diagnosticState.hasExactAlarmPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tr("알람 권한 설정", "Alarm Settings") else null,
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                try {
                                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                }
                            }
                        }
                    )

                    // 6. 앱 내부 라이브 액티비티 스위치
                    DiagnosticItemCard(
                        title = tr("앱 내부 라이브 액티비티 활성화", "In-App Live Activity Toggle"),
                        description = tr(
                            "앱 설정에서 실시간 알림 표시 기능이 켜져 있는지 확인합니다.",
                            "Checks whether live notifications are enabled in app settings."
                        ),
                        isGranted = diagnosticState.isLiveNotificationEnabledInApp,
                        statusText = if (diagnosticState.isLiveNotificationEnabledInApp) tr("켜짐 (ON)", "ON") else tr("꺼짐 (OFF)", "OFF"),
                        actionLabel = if (!diagnosticState.isLiveNotificationEnabledInApp) tr("지금 켜기", "Turn On") else null,
                        onAction = {
                            onToggleLiveNotificationInApp(true)
                            refreshDiagnostics()
                        }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            refreshDiagnostics()
                            Toast.makeText(
                                context,
                                context.tr("상태 진단이 새로고침되었습니다.", "Diagnostics refreshed."),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("진단 재실행", "Re-run Check"), fontSize = 13.sp)
                    }

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(tr("확인 완료", "Done"), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticSummaryBanner(state: LiveActivityDiagnosticState) {
    val isReady = state.isAllCriticalGranted
    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
    }
    val contentColor = if (isReady) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.Info,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isReady) tr("실시간 알림 사용 준비 완료", "Live Activity Ready") else tr("일부 권한 조치 필요", "Action Needed for Permissions"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = contentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isReady) {
                        tr(
                            "필수 알림 권한 및 전체화면 인텐트가 허용되어 실시간 라이브 액티비티가 정상 동작합니다.",
                            "All required notification and full-screen intent permissions are granted."
                        )
                    } else {
                        tr(
                            "붉은색으로 표시된 권한 항목의 '설정' 버튼을 눌러 허용해 주시면 실시간 알림이 활성화됩니다.",
                            "Tap the settings button on items highlighted in red to enable live notifications."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = contentColor.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun DiagnosticItemCard(
    title: String,
    description: String,
    isGranted: Boolean,
    statusText: String,
    actionLabel: String? = null,
    onAction: () -> Unit = {}
) {
    val statusColor = if (isGranted) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
        border = BorderStroke(
            1.dp,
            if (isGranted) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isGranted) Icons.Default.CheckCircle else Icons.Default.Cancel,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusColor.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, statusColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onAction,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(actionLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Default.ArrowForward, contentDescription = null, modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SamsungNowBarGuideCard(
    state: LiveActivityDiagnosticState,
    onOpenDeveloperOptions: () -> Unit
) {
    val context = LocalContext.current
    val tierBadge = state.deviceProfile?.let {
        SamsungLiveUpdateGuide.displayTierBadge(state.samsungTier, it)
    } ?: "Samsung One UI"
    val delayedNote = state.delayedVerdict?.let { verdict ->
        val devState = when (verdict.developerOptionsEnabled) {
            true -> tr("개발자 옵션 ON", "Dev Options ON")
            false -> tr("개발자 옵션 OFF", "Dev Options OFF")
            null -> tr("개발자 옵션 미확인", "Dev Options Unknown")
        }
        tr(
            "지연 재확인 결과: FLAG_PROMOTED_ONGOING=${verdict.delayedFlagPromoted} · $devState",
            "Delayed recheck: FLAG_PROMOTED_ONGOING=${verdict.delayedFlagPromoted} · $devState"
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("samsung_now_bar_guide_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeveloperMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = SamsungLiveUpdateGuide.guideTitle(context),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = tierBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = SamsungLiveUpdateGuide.guideText(context),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.92f)
            )

            if (delayedNote != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = delayedNote,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(
                    onClick = onOpenDeveloperOptions,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_samsung_dev_options_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("개발자 옵션 열기", "Open Developer Options"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

