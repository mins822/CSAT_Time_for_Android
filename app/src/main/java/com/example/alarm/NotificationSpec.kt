package com.example.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.utils.tr

/**
 * 기능별 알림 채널·그룹·ID 중앙 규격 (설계서 §8).
 *
 * - 기존 4개 채널 ID와 중요도는 사용자 알림 설정 호환을 위해 그대로 보존합니다.
 *   (`csat_timer_live_update_channel_v2`, `alarm_live_update_channel_v2`,
 *    `alarm_sound_channel_v3`, `alarm_notification_channel_v3`)
 * - 신규 채널(`stopwatch_live_v1`, `schedule_alert_v1`, `dday_v1`, `study_reminder_v1`)과
 *   4개 채널 그룹(`group_timer`, `group_reservation`, `group_schedule`, `group_study`)을 추가합니다.
 */
object NotificationSpec {
    // Channel Groups
    const val GROUP_TIMER = "group_timer"
    const val GROUP_RESERVATION = "group_reservation"
    const val GROUP_SCHEDULE = "group_schedule"
    const val GROUP_STUDY = "group_study"

    // Preserved Existing Channels (DO NOT CHANGE ID OR IMPORTANCE)
    const val CHANNEL_TIMER_LIVE = TimerWakeLockService.CHANNEL_ID // "csat_timer_live_update_channel_v2"
    const val CHANNEL_ALARM_LIVE = AlarmExecutionService.CHANNEL_ID // "alarm_live_update_channel_v2"
    const val CHANNEL_ALARM_SOUND = AlarmExecutionService.CHANNEL_ID_SOUND // "alarm_sound_channel_v3"
    const val CHANNEL_ALARM_NOTIFICATION = AlarmExecutionService.CHANNEL_ID_NOTIFICATION // "alarm_notification_channel_v3"
    const val LEGACY_TIMER_CHANNEL = "csat_timer_wakelock_channel"

    // New Separated Channels
    const val CHANNEL_STOPWATCH_LIVE = "stopwatch_live_v1"
    const val CHANNEL_SCHEDULE_ALERT = "schedule_alert_v1"
    const val CHANNEL_DDAY = "dday_v1"
    const val CHANNEL_STUDY_REMINDER = "study_reminder_v1"

    // Notification IDs
    const val ID_TIMER_LIVE = TimerWakeLockService.NOTIFICATION_ID // 41029
    const val ID_ALARM_EXECUTION = AlarmExecutionService.NOTIFICATION_ID // 8801
    const val ID_SCHEDULE_ALERT_BASE = 51000
    const val ID_DDAY_SUMMARY = 52000
    const val ID_STUDY_REMINDER = 53000
}

object NotificationChannels {

    /**
     * 모든 알림 채널 그룹 및 채널을 멱등(idempotent)하게 등록합니다.
     * Android 8.0 (API 26) 미만에서는 아무 작업도 수행하지 않습니다.
     */
    fun ensureAll(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        runCatching {
            if (nm.getNotificationChannel(NotificationSpec.LEGACY_TIMER_CHANNEL) != null) {
                nm.deleteNotificationChannel(NotificationSpec.LEGACY_TIMER_CHANNEL)
            }
        }

        val groups = listOf(
            NotificationChannelGroup(
                NotificationSpec.GROUP_TIMER,
                context.tr("타이머·스톱워치", "Timer & Stopwatch")
            ),
            NotificationChannelGroup(
                NotificationSpec.GROUP_RESERVATION,
                context.tr("사운드·타종 예약", "Sound & Bell Reservations")
            ),
            NotificationChannelGroup(
                NotificationSpec.GROUP_SCHEDULE,
                context.tr("일정·D-Day", "Schedule & D-Day")
            ),
            NotificationChannelGroup(
                NotificationSpec.GROUP_STUDY,
                context.tr("학습 관리", "Study Management")
            )
        )
        nm.createNotificationChannelGroups(groups)

        val channels = listOf(
            // 1. 기존 수능 타종 타이머 Live Update (IMPORTANCE_DEFAULT 보존)
            NotificationChannel(
                NotificationSpec.CHANNEL_TIMER_LIVE,
                context.tr("수능 타이머 실시간 정보 (Live Update)", "CSAT Timer Live Updates"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                group = NotificationSpec.GROUP_TIMER
                description = context.tr(
                    "실행 중인 수능 타종 타이머 카운트다운 및 진행 상태를 상태바 칩과 잠금화면에 표시합니다.",
                    "Shows live CSAT bell timer countdown and progress in the status bar chip and lock screen."
                )
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 2. 신규 스톱워치 전용 Live Update (IMPORTANCE_DEFAULT)
            NotificationChannel(
                NotificationSpec.CHANNEL_STOPWATCH_LIVE,
                context.tr("스톱워치 실시간 측정 (Live Update)", "Stopwatch Live Updates"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                group = NotificationSpec.GROUP_TIMER
                description = context.tr(
                    "실행 중인 스톱워치 경과 시간과 랩 기록 상태를 실시간 알림으로 표시합니다.",
                    "Shows live stopwatch elapsed time and lap status in an ongoing notification."
                )
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 3. 기존 예약 실시간 정보 (IMPORTANCE_HIGH 보존, 명칭만 명확화)
            NotificationChannel(
                NotificationSpec.CHANNEL_ALARM_LIVE,
                context.tr("실시간 예약 알림 (Live Update)", "Live Schedule Updates"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                group = NotificationSpec.GROUP_RESERVATION
                description = context.tr(
                    "예약된 사운드·타종 카운트다운 및 실행 상태를 상태바 칩과 잠금화면에 표시합니다.",
                    "Displays live countdowns and active playback for scheduled sounds and bells."
                )
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 4. 기존 사운드 카테고리 (IMPORTANCE_HIGH 보존)
            NotificationChannel(
                NotificationSpec.CHANNEL_ALARM_SOUND,
                context.tr("사운드 카테고리 (미디어)", "Sound Category (Media)"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                group = NotificationSpec.GROUP_RESERVATION
                description = context.tr(
                    "음악 및 미디어 사운드 예약 재생 알림 카테고리입니다.",
                    "Notification channel for music and media sound schedules."
                )
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 5. 기존 단발 알림 카테고리 (IMPORTANCE_HIGH 보존)
            NotificationChannel(
                NotificationSpec.CHANNEL_ALARM_NOTIFICATION,
                context.tr("알림 카테고리 (알림음 및 신호)", "Alert Category (Chimes & Signals)"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                group = NotificationSpec.GROUP_RESERVATION
                description = context.tr(
                    "단발 알림 및 신호음 카테고리입니다.",
                    "Notification channel for one-shot alerts and signal tones."
                )
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 6. 신규 일정 알림 (IMPORTANCE_HIGH)
            NotificationChannel(
                NotificationSpec.CHANNEL_SCHEDULE_ALERT,
                context.tr("시험·수업·개인 일정 알림", "Exam, Class & Personal Schedule Alerts"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                group = NotificationSpec.GROUP_SCHEDULE
                description = context.tr(
                    "시험·모의고사, 수업·학원, 개인 일정의 사전 알림을 표시합니다.",
                    "Shows reminders for exams, classes, and personal schedules."
                )
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 7. 신규 D-Day 알림 (IMPORTANCE_DEFAULT)
            NotificationChannel(
                NotificationSpec.CHANNEL_DDAY,
                context.tr("D-Day 리마인더", "D-Day Reminders"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                group = NotificationSpec.GROUP_SCHEDULE
                description = context.tr(
                    "등록된 D-Day 목표 일정 카운트다운 알림을 표시합니다.",
                    "Shows countdown reminders for your D-Day milestones."
                )
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },

            // 8. 신규 학습 리마인더 (IMPORTANCE_DEFAULT)
            NotificationChannel(
                NotificationSpec.CHANNEL_STUDY_REMINDER,
                context.tr("학습 계획·기록 리마인더", "Study Plan & Record Reminders"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                group = NotificationSpec.GROUP_STUDY
                description = context.tr(
                    "오늘의 학습 계획 및 기록 마감 리마인더를 표시합니다.",
                    "Shows daily study plan and study record reminders."
                )
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )

        nm.createNotificationChannels(channels)
    }

    /**
     * Android 14 (API 34) 이상에서 전체 화면 인텐트(`USE_FULL_SCREEN_INTENT`) 사용 가능 여부를 안전하게 확인합니다.
     */
    fun canUseFullScreenIntentSafely(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return runCatching { nm.canUseFullScreenIntent() }.getOrDefault(false)
    }
}
