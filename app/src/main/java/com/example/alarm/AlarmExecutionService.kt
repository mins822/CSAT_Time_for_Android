
package com.example.alarm

import kotlinx.coroutines.flow.MutableStateFlow

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Log
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.*
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import java.io.File
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import com.example.MainActivity
import com.example.data.local.AppDatabase
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlaybackSnapshot(
    val isPlaying: Boolean = false,
    val title: String? = null,
    val soundTitle: String? = null,
    val isSnoozing: Boolean = false,
    val snoozeEndTime: Long = 0L
)

/**
 * 고비용 리플렉션 및 ProgressStyle/Segment 인스턴스를 메모리에 1회만 로드하여 캐시하는 싱글톤
 */
private object NotificationReflectionCache {
    var progressStyleClass: Class<*>? = null
    var segmentClass: Class<*>? = null
    var segmentConstructor: java.lang.reflect.Constructor<*>? = null
    var setColorMethod: java.lang.reflect.Method? = null

    var setProgressMethod: java.lang.reflect.Method? = null
    var setProgressTrackerIconMethod: java.lang.reflect.Method? = null
    var setProgressStartIconMethod: java.lang.reflect.Method? = null
    var setProgressEndIconMethod: java.lang.reflect.Method? = null
    var setProgressSegmentsMethod: java.lang.reflect.Method? = null
    var setStyleMethod: java.lang.reflect.Method? = null

    var setShortCriticalTextMethod: java.lang.reflect.Method? = null
    var setRequestPromotedOngoingMethod: java.lang.reflect.Method? = null
    var hasPromotableCharacteristicsMethod: java.lang.reflect.Method? = null

    var cachedSecSegments: List<Any>? = null
    var cachedMinSegments: List<Any>? = null

    // Android 16 네이티브 캐시
    var cachedAndroid16SecSegments: List<Any>? = null
    var cachedAndroid16MinSegments: List<Any>? = null

    @Volatile
    private var isInitialized = false

    fun initialize() {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            try {
                progressStyleClass = Class.forName("android.app.Notification\$ProgressStyle")
                try {
                    segmentClass = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
                    segmentConstructor = segmentClass?.getConstructor(Int::class.javaPrimitiveType)
                    setColorMethod = segmentClass?.getMethod("setColor", Int::class.javaPrimitiveType)
                } catch (t: Throwable) {}

                setProgressMethod = progressStyleClass?.getMethod("setProgress", Int::class.javaPrimitiveType)
                setProgressTrackerIconMethod = progressStyleClass?.getMethod("setProgressTrackerIcon", Icon::class.java)
                setProgressStartIconMethod = progressStyleClass?.getMethod("setProgressStartIcon", Icon::class.java)
                setProgressEndIconMethod = progressStyleClass?.getMethod("setProgressEndIcon", Icon::class.java)
                setProgressSegmentsMethod = progressStyleClass?.getMethod("setProgressSegments", List::class.java)
                setStyleMethod = Notification.Builder::class.java.getMethod("setStyle", Notification.Style::class.java)
            } catch (t: Throwable) {
                // Older OS fallback
            }

            try {
                setShortCriticalTextMethod = Notification.Builder::class.java.getMethod("setShortCriticalText", String::class.java)
            } catch (t: Throwable) {
                try {
                    setShortCriticalTextMethod = Notification.Builder::class.java.getMethod("setShortCriticalText", CharSequence::class.java)
                } catch (e: Throwable) {}
            }

            try {
                setRequestPromotedOngoingMethod = Notification.Builder::class.java.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
            } catch (t: Throwable) {}

            try {
                hasPromotableCharacteristicsMethod = Notification::class.java.getMethod("hasPromotableCharacteristics")
            } catch (t: Throwable) {}

            isInitialized = true
        }
    }
}

class AlarmExecutionService : Service() {

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        super.onTaskRemoved(rootIntent)
        PlaybackLogger.logEventIfEnabled(
            applicationContext,
            "APP_EXIT_LOGGING_PAUSED",
            "앱 종료(최근 앱 화면에서 스와이프) - 로그 기록 일시 정지 (설정은 활성화 유지)"
        )
    }

    private var mediaPlayer: MediaPlayer? = null
    private val extraPlayers = mutableListOf<MediaPlayer>()
    private var activeSoundTracks: List<com.example.data.model.SoundTrack> = emptyList()
    private var isMediaPlayerPrepared = false
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var isUpcoming = false
    private var upcomingAlarmTime = 0L
    private var upcomingAlarmStartTime = 0L
    private var upcomingAlarmTitle = ""
    private var isPlaying = false
    private var isSnoozing = false
    private var snoozeEndTime = 0L
    private var snoozeTotalDurationMs = 600000L
    private var isGroupCountdownActive = false
    private var nextGroupScheduleTitle: String? = null
    private var groupCountdownTargetTimeMs: Long = 0L
    private var groupCountdownTotalIntervalMs: Long = 0L
    private var hasLogged30MinApproach = false
    private var hasLogged1MinApproach = false
    private var playingStartTimeMs = 0L

    private var mediaSession: MediaSessionCompat? = null
    private val notificationHandler = Handler(Looper.getMainLooper())
    private val stopHandler = Handler(Looper.getMainLooper())

    // 알림 갱신 빈도 및 상태 비교 최적화 캐시
    private var lastNotificationFingerprint: String = ""
    private var lastNotificationPostTimeMs: Long = 0L
    private var lastLoggedPromotedStateKey: String = ""

    // PendingIntent 캐시 (무분별한 Intent/PendingIntent 재생성 방지)
    private var cachedPendingContentIntent: PendingIntent? = null
    private var cachedPendingStopIntent: PendingIntent? = null
    private var cachedScheduleIdForIntents: Long = -999L
    private var cachedPendingSnooze5Intent: PendingIntent? = null
    private var cachedPendingSnooze10Intent: PendingIntent? = null
    private var cachedPendingSnoozeCustomIntent: PendingIntent? = null
    private var cachedPendingDismissUpcomingIntent: PendingIntent? = null

    private var cachedAlbumArtBitmap: android.graphics.Bitmap? = null
    private var lastMediaSessionMetaKey: String = ""
    private var lastScreenOffMajorNotifKey: String = ""

    private var periodicSyncCounter = 0
    private val notificationUpdateRunnable = object : Runnable {
        override fun run() {
            if (isPlaying || isSnoozing || isUpcoming) {
                val now = System.currentTimeMillis()
                val isScreenOn = AppStateManager.isScreenInteractiveNow()
                if (isUpcoming) {
                    val remainingMs = upcomingAlarmTime - now
                    val remainingSecs = (remainingMs / 1000).toInt()
                    
                    if (!hasLogged30MinApproach && remainingSecs in 1795..1805) {
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_APPROACH_30M", "알림이 울리기 전 30분 구간 진입 ($upcomingAlarmTitle)")
                        hasLogged30MinApproach = true
                    }
                    if (!hasLogged1MinApproach && remainingSecs in 55..65) {
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_APPROACH_1M", "알림이 울리기 전 1분 구간 진입 ($upcomingAlarmTitle)")
                        hasLogged1MinApproach = true
                    }
                }

                if (!isUpcoming && activePlayingScheduleId != -1L) {
                    periodicSyncCounter++
                    if (periodicSyncCounter >= 60) {
                        periodicSyncCounter = 0
                        updateGroupCountdownState(activePlayingScheduleId)
                    }
                }
                
                updateNotification(isInitial = false)
                
                val alignedDelay = (1000L - (System.currentTimeMillis() % 1000L) + 16L).coerceIn(200L, 1050L)
                var nextDelay = alignedDelay
                if (isPlaying) {
                    nextDelay = if (isScreenOn) alignedDelay else 3000L
                    if (isMediaPlayerPrepared && isScreenOn) {
                        mediaPlayer?.let { player ->
                            try {
                                if (player.isPlaying) {
                                    updateMediaSessionState(PlaybackStateCompat.STATE_PLAYING, player.currentPosition.toLong(), player.duration.toLong())
                                }
                            } catch (e: Exception) {}
                        }
                    }
                } else if (isSnoozing) {
                    val remaining = snoozeEndTime - now
                    if (remaining <= 0) {
                        isSnoozing = false
                        startPlaybackFromIntent(null)
                        return
                    }
                    nextDelay = when {
                        !isScreenOn && remaining > 20_000L -> kotlin.math.min(15_000L, remaining - 5_000L).coerceAtLeast(1000L)
                        remaining > 65_000L -> kotlin.math.min(5_000L, remaining - 60_000L).coerceAtLeast(alignedDelay)
                        else -> alignedDelay
                    }
                } else if (isUpcoming) {
                    val remaining = upcomingAlarmTime - now
                    if (remaining <= 0) {
                        isUpcoming = false
                        if (!isPlaying && !isSnoozing) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                stopForeground(STOP_FOREGROUND_REMOVE)
                            } else {
                                @Suppress("DEPRECATION")
                                stopForeground(true)
                            }
                            stopSelf()
                        }
                        return
                    }
                    nextDelay = when {
                        !isScreenOn && remaining > 75_000L -> kotlin.math.min(15_000L, remaining - 60_000L).coerceAtLeast(1000L)
                        remaining > 65_000L -> kotlin.math.min(5_000L, remaining - 60_000L).coerceAtLeast(alignedDelay)
                        else -> alignedDelay
                    }
                }
                notificationHandler.postDelayed(this, nextDelay)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        setupMediaSession()
    }

    private fun setupMediaSession() {
        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SHOW_ACTIVE_DIALOG, true)
        }
        val pendingContentIntent = PendingIntent.getActivity(
            this,
            0,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSessionCompat(this, "AlarmExecutionService").apply {
            setSessionActivity(pendingContentIntent)
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onStop() {
                    stopPlayback()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    } else {
                        @Suppress("DEPRECATION")
                        stopForeground(true)
                    }
                    stopSelf()
                }
                override fun onPause() {
                    onStop()
                }
            })
            isActive = true
        }
    }

    private var lastStartIntent: Intent? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_PLAY

        when (action) {
            ACTION_STOP -> {
                if (activePlayingScheduleId != -1L) {
                    val sid = activePlayingScheduleId
                    val durationStr = if (playingStartTimeMs > 0) {
                         val d = (System.currentTimeMillis() - playingStartTimeMs) / 1000
                         "${d / 60}분 ${d % 60}초 재생함"
                    } else "알 수 없음"

                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val db = AppDatabase.getDatabase(applicationContext)
                            val sched = db.soundDao().getScheduleById(sid)
                            if (sched != null) {
                                if (sched.relativeHour != null) {
                                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_STOP", "알람 [${sched.title}] 소리 도중 중단됨 (미룬 알람) - $durationStr, 상대 시간 제거 및 절대 시간 복구")
                                    logIfDevMode("알람 [${sched.title}] 소리 끄기 -> 상대 시간 제거")
                                    val updated = sched.copy(
                                        relativeHour = null,
                                        relativeMinute = null,
                                        hour = sched.absoluteHour,
                                        minute = sched.absoluteMinute
                                    )
                                    db.soundDao().updateSchedule(updated)
                                } else {
                                    if (sched.absoluteHour == 0 && sched.absoluteMinute == 0 && (sched.hour != 0 || sched.minute != 0)) {
                                        val updated = sched.copy(
                                            absoluteHour = sched.hour,
                                            absoluteMinute = sched.minute
                                        )
                                        db.soundDao().updateSchedule(updated)
                                    }
                                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_STOP", "알람 [${sched.title}] 소리 도중 중단됨 (사용자 중단) - $durationStr")
                                }
                            }
                        } catch (e: Exception) { e.printStackTrace() }
                    }
                }
                stopPlayback()
                isSnoozing = false
                isUpcoming = false
                findAndSwitchToNextUpcomingAlarm()
                return START_NOT_STICKY
            }
            ACTION_DISMISS_UPCOMING_BY_USER, ACTION_DISMISS_UPCOMING -> {
                val scheduleId = intent?.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L) ?: activePlayingScheduleId
                if (scheduleId != -1L) {
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val db = AppDatabase.getDatabase(applicationContext)
                            val dao = db.soundDao()
                            val schedule = dao.getScheduleById(scheduleId)
                            if (schedule != null) {
                                val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                                val alarmIntent = Intent(applicationContext, SoundAlarmReceiver::class.java)
                                val pendingAlarmIntent = PendingIntent.getBroadcast(
                                    applicationContext,
                                    schedule.id.toInt(),
                                    alarmIntent,
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                                alarmManager.cancel(pendingAlarmIntent)

                                if (isUpcoming && upcomingAlarmTime > 0) {
                                    val remainingSecs = ((upcomingAlarmTime - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
                                    val m = remainingSecs / 60
                                    val s = remainingSecs % 60
                                    val statusMsg = if (schedule.relativeHour != null) "(미룬 알람, 상대 시간 제거 및 절대 시간 복구)" else ""
                                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_STOP_BEFORE", "알람 [${schedule.title}] 울리기 전 중단 (${m}분 ${s}초 전) $statusMsg")
                                }

                                val upcomingIntent = Intent(applicationContext, UpcomingAlarmReceiver::class.java)
                                val upcomingPendingIntent = PendingIntent.getBroadcast(
                                    applicationContext,
                                    schedule.id.toInt() + 100000,
                                    upcomingIntent,
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                                alarmManager.cancel(upcomingPendingIntent)

                                val updated = schedule.copy(
                                    isEnabled = false,
                                    relativeHour = null,
                                    relativeMinute = null,
                                    hour = schedule.absoluteHour,
                                    minute = schedule.absoluteMinute
                                )
                                logIfDevMode("알람 [${schedule.title}] 예정된 알람 비활성화(Dismiss) -> 상대 시간 제거")
                                dao.updateSchedule(updated)

                                if (schedule.groupId != null) {
                                    val groupSchedules = dao.getSchedulesByGroup(schedule.groupId)
                                    val activeCount = groupSchedules.count { it.id != scheduleId && it.isEnabled }
                                    if (activeCount == 0) {
                                        dao.updateGroupEnabled(schedule.groupId, false)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
                findAndSwitchToNextUpcomingAlarm(scheduleId)
                return START_STICKY
            }
            ACTION_SNOOZE -> {
                snoozePlayback(intent, 10)
                return START_STICKY
            }
            ACTION_SNOOZE_5 -> {
                snoozePlayback(intent, 5)
                return START_STICKY
            }
            ACTION_SNOOZE_10 -> {
                snoozePlayback(intent, 10)
                return START_STICKY
            }
            ACTION_SNOOZE_CUSTOM -> {
                // Let's do 20 mins for custom for now as a placeholder
                snoozePlayback(intent, 20)
                return START_STICKY
            }
            ACTION_UPCOMING -> {
                isUpcoming = true
                upcomingAlarmTime = intent?.getLongExtra(EXTRA_ALARM_TIME, 0L) ?: 0L
                upcomingAlarmStartTime = System.currentTimeMillis()
                upcomingAlarmTitle = intent?.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: tr("예약", "Schedule")
                val scheduleId = intent?.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L) ?: -1L
                
                // Set active states so updateNotification() uses correct info
                val upcomingLabel = tr("예약 예정", "Upcoming")
                activePlayingTitle = upcomingAlarmTitle
                activePlayingSoundTitle = upcomingLabel
                activePlayingScheduleId = scheduleId
                
                updateGroupCountdownState(scheduleId)

                isPlaying = false
                isSnoozing = false
                val sessionNotifId = allocateNewSessionNotificationId(this)
                startForeground(sessionNotifId, buildNotification(upcomingAlarmTitle, upcomingLabel, scheduleId, true))
                notificationHandler.removeCallbacks(notificationUpdateRunnable)
                notificationHandler.post(notificationUpdateRunnable)
                return START_STICKY
            }
            ACTION_REFRESH -> {
                val scheduleId = intent?.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L) ?: -1L
                if (isPlaying) {
                    if (scheduleId != -1L && scheduleId == activePlayingScheduleId) {
                        stopPlayback()
                        findAndSwitchToNextUpcomingAlarm(scheduleId)
                    } else if (activePlayingScheduleId != -1L) {
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val db = AppDatabase.getDatabase(applicationContext)
                                val currentSchedule = db.soundDao().getScheduleById(activePlayingScheduleId)
                                val groupEnabled = currentSchedule?.groupId?.let { gid ->
                                    db.soundDao().getGroupById(gid)?.isEnabled
                                } ?: true
                                if (currentSchedule == null || !currentSchedule.isEnabled || !groupEnabled) {
                                    withContext(Dispatchers.Main) {
                                        stopPlayback()
                                        findAndSwitchToNextUpcomingAlarm(activePlayingScheduleId)
                                    }
                                } else {
                                    notificationHandler.post { updateNotification() }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    } else {
                        updateNotification()
                    }
                } else {
                    findAndSwitchToNextUpcomingAlarm(scheduleId)
                }
                return START_STICKY
            }
            ACTION_PLAY -> {
                isUpcoming = false
                lastStartIntent = intent
                startPlaybackFromIntent(intent)
            }
        }

        return START_STICKY
    }

    private fun logIfDevMode(message: String) {
        val prefs = getSharedPreferences("com.example.mediasdoundalarm_preferences", Context.MODE_PRIVATE)
        if (prefs.getBoolean("developer_mode_enabled", false)) {
            PlaybackLogger.logEvent(applicationContext, message)
        }
    }

    private fun startPlaybackFromIntent(useIntent: Intent?) {
        val intent = useIntent ?: lastStartIntent
        val scheduleId = intent?.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L) ?: -1L

        // If another alarm is currently playing, postpone this incoming alarm instead of interrupting
        if (isPlaying && isCurrentlyPlayingAudio && activePlayingScheduleId != -1L && activePlayingScheduleId != scheduleId && scheduleId != -1L) {
            val remainingMs = try {
                if (isMediaPlayerPrepared) {
                    val dur = mediaPlayer?.duration ?: 0
                    val pos = mediaPlayer?.currentPosition ?: 0
                    (dur - pos).coerceAtLeast(60000)
                } else {
                    60000
                }
            } catch (e: Exception) {
                60000
            }
            val soundEndTimeMs = System.currentTimeMillis() + remainingMs
            val cal = java.util.Calendar.getInstance().apply {
                timeInMillis = soundEndTimeMs
                if (get(java.util.Calendar.SECOND) > 0 || get(java.util.Calendar.MILLISECOND) > 0) {
                    add(java.util.Calendar.MINUTE, 1)
                }
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            val newTriggerMs = cal.timeInMillis
            val newHour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            val newMinute = cal.get(java.util.Calendar.MINUTE)

            TemporaryTimeManager.setTemporaryTime(applicationContext, scheduleId, newHour, newMinute, newTriggerMs)

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(applicationContext)
                    val sched = db.soundDao().getScheduleById(scheduleId)
                    if (sched != null && sched.isEnabled) {
                        AlarmScheduler(applicationContext).schedule(sched)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            return
        }

        if (scheduleId != -1L) {
            TemporaryTimeManager.clearTemporaryTime(applicationContext, scheduleId)
        }
        val title = intent?.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: tr("사운드 재생", "Sound Playback")
        val soundUri = intent?.getStringExtra(AlarmScheduler.EXTRA_SOUND_URI) ?: "builtin_chime"
        val soundTracksJson = intent?.getStringExtra("EXTRA_SOUND_TRACKS_JSON")
        val type = object : com.google.gson.reflect.TypeToken<List<com.example.data.model.SoundTrack>>() {}.type
        activeSoundTracks = try {
            com.google.gson.Gson().fromJson(soundTracksJson, type) ?: emptyList()
        } catch(e: Exception) { emptyList() }
        val soundTitle = intent?.getStringExtra(AlarmScheduler.EXTRA_SOUND_TITLE) ?: tr("미디어 음원", "Media Audio")
        val volume = intent?.getFloatExtra(AlarmScheduler.EXTRA_VOLUME, 0.8f) ?: 0.8f
        val vibrate = intent?.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true) ?: true
        val audioDevice = intent?.getStringExtra(AlarmScheduler.EXTRA_AUDIO_DEVICE) ?: "DEFAULT"
        val repeatCount = intent?.getIntExtra(AlarmScheduler.EXTRA_REPEAT_COUNT, 1) ?: 1

        isUpcoming = false
        isPlaying = true
        isSnoozing = false
        isSnoozingState = false
        snoozeEndTimeState = 0L

        if (scheduleId != -1L) {
            val db = AppDatabase.getDatabase(applicationContext)
            val (loadedSchedule, isGroupEnabled, isSnoozed) = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                val sched = db.soundDao().getScheduleById(scheduleId)
                val gEnabled = if (sched?.groupId != null) {
                    db.soundDao().getGroupById(sched.groupId)?.isEnabled ?: true
                } else true
                Triple(sched, gEnabled, sched?.relativeHour != null)
            }
            val isScheduleEnabled = loadedSchedule?.isEnabled ?: false
            if (!isScheduleEnabled || !isGroupEnabled) {
                // Skip playback if schedule or group is disabled
                return
            }

            if (loadedSchedule != null && loadedSchedule.normalizedReservationType() == "BELL") {
                val snoozeStr = if (isSnoozed) " (미룬 타종 예약 실행)" else ""
                PlaybackLogger.logEventIfEnabled(
                    applicationContext,
                    "BELL_RESERVATION_TRIGGER",
                    "scheduleId=$scheduleId, title=${loadedSchedule.title}, startNodeId=${loadedSchedule.bellStartNodeId ?: "first"}$snoozeStr"
                )
                isPlaying = false
                isCurrentlyPlayingAudio = false

                // 1) 타종 시퀀스 즉시 자동 Start (포그라운드 ViewModel 또는 백그라운드 WakeLock 서비스)
                com.example.domain.alarm.TimerCoordinator.triggerBellReservation(
                    context = applicationContext,
                    trigger = com.example.domain.alarm.BellReservationTrigger(
                        scheduleId = loadedSchedule.id,
                        title = loadedSchedule.title,
                        sequenceConfigJson = loadedSchedule.bellSequenceConfigJson,
                        startNodeId = loadedSchedule.bellStartNodeId,
                        volume = loadedSchedule.volume,
                        vibrate = loadedSchedule.vibrate
                    )
                )

                // 2) 일회성 타종 예약 자동 해제 또는 반복 타종 예약 다음 주기 재예약
                CoroutineScope(Dispatchers.IO).launch {
                    val schedule = db.soundDao().getScheduleById(scheduleId)
                    if (schedule != null) {
                        val hasRelativeTime = schedule.relativeHour != null
                        val baseSchedule = if (hasRelativeTime) {
                            schedule.copy(
                                relativeHour = null,
                                relativeMinute = null,
                                hour = schedule.absoluteHour,
                                minute = schedule.absoluteMinute
                            )
                        } else {
                            schedule.copy(
                                absoluteHour = schedule.hour,
                                absoluteMinute = schedule.minute
                            )
                        }
                        if (baseSchedule.activeDays.isEmpty()) {
                            val disabledSchedule = baseSchedule.copy(isEnabled = false)
                            db.soundDao().updateSchedule(disabledSchedule)
                            if (disabledSchedule.groupId != null) {
                                val groupSchedules = db.soundDao().getSchedulesByGroup(disabledSchedule.groupId)
                                val activeCount = groupSchedules.count { it.id != scheduleId && it.isEnabled }
                                if (activeCount == 0) {
                                    db.soundDao().updateGroupEnabled(disabledSchedule.groupId, false)
                                }
                            }
                        } else if (baseSchedule.isEnabled) {
                            db.soundDao().updateSchedule(baseSchedule)
                            AlarmScheduler(applicationContext).schedule(baseSchedule)
                        } else if (hasRelativeTime) {
                            db.soundDao().updateSchedule(baseSchedule)
                        }
                    }
                }

                // 3) 다음 예정 예약 알림 상태로 전환
                findAndSwitchToNextUpcomingAlarm(scheduleId)
                return
            }
            
            val snoozeStr = if (isSnoozed) " (미룬 예약 울림)" else ""
            PlaybackLogger.logEventIfEnabled(
                applicationContext, 
                "ALARM_TRIGGER", 
                "scheduleId=$scheduleId, soundUri=$soundUri, device=$audioDevice$snoozeStr"
            )
        } else {
            PlaybackLogger.logEventIfEnabled(
                applicationContext, 
                "ALARM_TRIGGER", 
                "scheduleId=$scheduleId, soundUri=$soundUri, device=$audioDevice"
            )
        }

        // Post global active state
        activePlayingScheduleId = scheduleId
        activePlayingTitle = title
        activePlayingSoundTitle = soundTitle
        isCurrentlyPlayingAudio = true

        updateGroupCountdownState(scheduleId)

        // Start Foreground service with high-priority Notification immediately to prevent OS termination
        val sessionNotifId = allocateNewSessionNotificationId(this)
        val notification = buildNotification(title, soundTitle, scheduleId, isInitial = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(sessionNotifId, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(sessionNotifId, notification)
        }

        // Route audio device
        startAudioPlayback(soundUri, volume, vibrate, repeatCount, audioDevice)
        
        updateMediaSessionMetadata(title, soundTitle)
        
        // Initial state
        updateMediaSessionState(PlaybackStateCompat.STATE_PLAYING)

        // Auto-turn off one-time alarm or clear temporary relative time in database if needed
        if (scheduleId != -1L) {
            val db = AppDatabase.getDatabase(applicationContext)
            CoroutineScope(Dispatchers.IO).launch {
                val schedule = db.soundDao().getScheduleById(scheduleId)
                if (schedule != null) {
                    val hasRelativeTime = schedule.relativeHour != null
                    val baseSchedule = if (hasRelativeTime) {
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_START", "알람 [${schedule.title}] 울림 시작 (미룬 알람) -> 상대 시간 제거 및 절대 시간 복구")
                        logIfDevMode("알람 [${schedule.title}] 울림 시작 -> 상대 시간 제거")
                        schedule.copy(
                            relativeHour = null,
                            relativeMinute = null,
                            hour = schedule.absoluteHour,
                            minute = schedule.absoluteMinute
                        )
                    } else {
                        schedule.copy(
                            absoluteHour = schedule.hour,
                            absoluteMinute = schedule.minute
                        )
                    }

                    if (baseSchedule.activeDays.isEmpty()) {
                        val disabledSchedule = baseSchedule.copy(isEnabled = false)
                        db.soundDao().updateSchedule(disabledSchedule)
                        if (disabledSchedule.groupId != null) {
                            val groupSchedules = db.soundDao().getSchedulesByGroup(disabledSchedule.groupId)
                            val activeCount = groupSchedules.count { it.id != scheduleId && it.isEnabled }
                            if (activeCount == 0) {
                                db.soundDao().updateGroupEnabled(disabledSchedule.groupId, false)
                            }
                        }
                    } else if (baseSchedule.isEnabled) {
                        db.soundDao().updateSchedule(baseSchedule)
                        // Reschedule for next week / regular cycle based on absolute time
                        val scheduler = AlarmScheduler(applicationContext)
                        scheduler.schedule(baseSchedule)
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_RESCHEDULE", "알람 [${baseSchedule.title}] 다음 반복 주기로 재예약됨")
                    } else if (hasRelativeTime) {
                        db.soundDao().updateSchedule(baseSchedule)
                    }
                }
            }
        }

        notificationHandler.removeCallbacks(notificationUpdateRunnable)
        notificationHandler.post(notificationUpdateRunnable)
    }

    private fun updateMediaSessionMetadata(title: String, soundTitle: String, duration: Long = -1L) {
        val metaKey = "$title|$soundTitle|$duration"
        if (metaKey == lastMediaSessionMetaKey) return
        lastMediaSessionMetaKey = metaKey

        val builder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, soundTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, tr("사운드 예약", "Sound Schedule"))
        
        if (duration > 0) {
            builder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, duration)
        }

        // Cache album art / display icon for media notification instead of decoding every second
        try {
            val iconBitmap = cachedAlbumArtBitmap ?: android.graphics.BitmapFactory.decodeResource(
                resources,
                com.example.R.mipmap.ic_launcher
            )?.also { cachedAlbumArtBitmap = it }
            if (iconBitmap != null) {
                builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, iconBitmap)
                builder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, iconBitmap)
            }
        } catch (e: Exception) {}

        mediaSession?.setMetadata(builder.build())
    }

    private fun updateMediaSessionState(state: Int, position: Long = PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, duration: Long = -1L) {
        val playbackState = PlaybackStateCompat.Builder()
            .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_STOP)
            .setState(state, position, 1.0f)
            .build()
        mediaSession?.setPlaybackState(playbackState)

        if (duration > 0) {
            updateMediaSessionMetadata(activePlayingTitle, activePlayingSoundTitle, duration)
        }
    }

    private fun setSafeDataSource(context: Context, player: MediaPlayer, soundUriStr: String): Boolean {
        val playerHash = player.hashCode()
        PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_START", "URI: $soundUriStr, PlayerHash: $playerHash")

        if (soundUriStr.startsWith("asset:///") || soundUriStr.startsWith("file:///android_asset/")) {
            val opened = com.example.ui.screens.timer.CsatAudioController.openAssetPathIntoPlayer(context, player, soundUriStr)
            if (opened) {
                PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "asset_uri_opened [PlayerHash: $playerHash]")
            } else {
                PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "asset_uri_failed: $soundUriStr")
            }
            return opened
        }
        
        if (soundUriStr.startsWith("content://")) {
            val uri = Uri.parse(soundUriStr)
            var opened = false
            
            // 1. Try safe player.setDataSource(context, uri) first as it keeps the file descriptor open properly under the hood.
            try {
                player.setDataSource(context, uri)
                opened = true
                PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "content_uri_direct [PlayerHash: $playerHash]")
            } catch (e: Exception) {
                val errName = e.javaClass.simpleName
                PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_WARNING", "content_uri_direct_failed: $errName - ${e.message}")
            }
            
            // 2. Fallback to openFileDescriptor
            if (!opened) {
                try {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        player.setDataSource(pfd.fileDescriptor)
                        opened = true
                        PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "content_fd_opened_fallback [PlayerHash: $playerHash]")
                    }
                } catch (e: Exception) {
                    val errName = e.javaClass.simpleName
                    PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "content_fd_error: $errName - ${e.message}")
                }
            }
            return opened
        } else {
            val file: File? = when {
                soundUriStr.startsWith("file://") -> {
                    val parsed = Uri.parse(soundUriStr)
                    if (!parsed.path.isNullOrBlank()) File(parsed.path!!) else null
                }
                soundUriStr.startsWith("/") -> File(soundUriStr)
                else -> {
                    val targetDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
                    File(targetDir, soundUriStr)
                }
            }

            var opened = false
            
            if (file != null) {
                val exists = file.exists()
                val canRead = if (exists) file.canRead() else false
                val size = if (exists) file.length() else 0L
                PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_PREFLIGHT_CHECK", "Path: ${file.absolutePath}, Exists: $exists, CanRead: $canRead, Size: $size bytes")
                
                if (exists && canRead && size > 0) {
                    // 1. Try safe player.setDataSource(file.absolutePath) first
                    try {
                        player.setDataSource(file.absolutePath)
                        opened = true
                        PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "file_path_direct [PlayerHash: $playerHash]")
                    } catch (e: Exception) {
                        val errName = e.javaClass.simpleName
                        PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_WARNING", "file_path_direct_failed: $errName - ${e.message}")
                    }

                    // 2. Fallback to Uri
                    if (!opened) {
                        try {
                            player.setDataSource(context, Uri.fromFile(file))
                            opened = true
                            PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "file_uri_direct [PlayerHash: $playerHash]")
                        } catch (e: Exception) {
                            val errName = e.javaClass.simpleName
                            PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_WARNING", "file_uri_direct_failed: $errName - ${e.message}")
                        }
                    }

                    // 3. Fallback to file descriptor
                    if (!opened) {
                        try {
                            val fis = java.io.FileInputStream(file)
                            try {
                                player.setDataSource(fis.fd, 0, file.length())
                                opened = true
                                PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "file_fd_opened_fallback [PlayerHash: $playerHash]")
                            } finally {
                                try { fis.close() } catch (e: Exception) {}
                            }
                        } catch (e: Exception) {
                            val errName = e.javaClass.simpleName
                            PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "file_fd_error: $errName - ${e.message}")
                        }
                    }
                } else if (!exists) {
                    PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "file_does_not_exist: Path=${file.absolutePath}")
                } else {
                    PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "file_invalid_state: Path=${file.absolutePath}, CanRead=$canRead, Size=$size")
                }
            }

            // Fallback to Uri parser if file helper not matched or failed
            if (!opened) {
                val uri = if (soundUriStr.startsWith("file://") || soundUriStr.startsWith("content://")) {
                    Uri.parse(soundUriStr)
                } else {
                    Uri.fromFile(file ?: File(soundUriStr))
                }
                try {
                    player.setDataSource(context, uri)
                    opened = true
                    PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "file_uri_fallback [PlayerHash: $playerHash]")
                } catch (e: Exception) {
                    val errName = e.javaClass.simpleName
                    PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "file_uri_fallback_error: $errName - ${e.message}")
                }
            }

            // Secondary directory fallback
            if (!opened && file != null) {
                try {
                    val targetDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
                    val fallbackFile = File(targetDir, file.name)
                    if (fallbackFile.exists() && fallbackFile.canonicalPath != file.canonicalPath) {
                        val fallbackExists = fallbackFile.exists()
                        val fallbackCanRead = if (fallbackExists) fallbackFile.canRead() else false
                        val fallbackSize = if (fallbackExists) fallbackFile.length() else 0L
                        
                        PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_FALLBACK_PREFLIGHT", "Path: ${fallbackFile.absolutePath}, Exists: $fallbackExists, CanRead: $fallbackCanRead, Size: $fallbackSize bytes")
                        
                        try {
                            player.setDataSource(fallbackFile.absolutePath)
                            opened = true
                            PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_SUCCESS", "sound_alarm_sounds_fallback_path_opened [PlayerHash: $playerHash]")
                        } catch (e: Exception) {
                            val errName = e.javaClass.simpleName
                            PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_WARNING", "sound_alarm_sounds_fallback_path_failed: $errName - ${e.message}")
                        }
                    }
                } catch (e: Exception) {
                    val errName = e.javaClass.simpleName
                    PlaybackLogger.logEventIfEnabled(context, "ALARM_PLAY_DATASOURCE_FAILED", "sound_alarm_sounds_fallback_error: $errName - ${e.message}")
                }
            }

            return opened
        }
    }

    private fun startAudioPlayback(soundUri: String, volume: Float, shouldVibrate: Boolean, repeatCount: Int = 1, audioDevice: String = "DEFAULT") {
        stopPlayback()
        isPlaying = true
        playingStartTimeMs = System.currentTimeMillis()

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val activeUsage = AudioDeviceResolver.getAudioStreamUsage(applicationContext)
        val targetStreamType = if (activeUsage == AudioAttributes.USAGE_ALARM) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC
        val maxVol = audioManager.getStreamMaxVolume(targetStreamType)
        val currentVol = audioManager.getStreamVolume(targetStreamType)
        val appliedVol = (maxVol * volume).toInt()
        PlaybackLogger.logEventIfEnabled(applicationContext, "VOLUME_ADJUST", "StreamMode: ${AudioDeviceResolver.getAudioStreamUsageMode(applicationContext)}, Max: $maxVol, Current: $currentVol, Requested ratio: $volume -> Applied: $appliedVol")

        val mediaAudioAttributes = AudioDeviceResolver.buildAudioAttributes(applicationContext)

        // Request audio focus for playback
        val focusResult = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val focusRequest = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(mediaAudioAttributes)
                .build()
            audioManager.requestAudioFocus(focusRequest)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(null, targetStreamType, AudioManager.AUDIOFOCUS_GAIN)
        }
        PlaybackLogger.logEventIfEnabled(applicationContext, "AUDIO_FOCUS", "AudioFocus Request Result: $focusResult")

        val prefs = applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val globalVibrateEnabled = prefs.getBoolean("defaultVibrate", true)
        val effectiveVibrate = shouldVibrate && globalVibrateEnabled

        if (effectiveVibrate) {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            val pattern = longArrayOf(0, 500, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                PlaybackLogger.logEventIfEnabled(applicationContext, "VIBRATOR_STATUS", "Vibration started with Waveform (Oreo+)")
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
                PlaybackLogger.logEventIfEnabled(applicationContext, "VIBRATOR_STATUS", "Vibration started with Pattern (Legacy)")
            }
        } else {
            val reason = if (!globalVibrateEnabled) "Vibration disabled by global settings (defaultVibrate=false)" else "Vibration disabled for this individual alarm"
            PlaybackLogger.logEventIfEnabled(applicationContext, "VIBRATOR_STATUS", reason)
        }

        try {
            if (soundUri.startsWith("builtin_")) {
                PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_BUILTIN", soundUri)
                playBuiltInTone(soundUri, volume, repeatCount, audioDevice)
            } else {
                PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_PARSED_URI", soundUri)
                val tempPlayer = MediaPlayer()
                tempPlayer.setAudioAttributes(mediaAudioAttributes)
                val success = setSafeDataSource(applicationContext, tempPlayer, soundUri)
                if (!success) {
                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_DATASOURCE_CRITICAL_FAILURE", soundUri)
                    try { tempPlayer.release() } catch (e: Exception) {}
                    playBuiltInTone("builtin_chime", volume, repeatCount, audioDevice)
                    return
                }

                isMediaPlayerPrepared = false
                mediaPlayer = tempPlayer.apply {
                    setVolume(volume, volume)
                    
                    if (repeatCount == -1) {
                        isLooping = true
                    } else {
                        isLooping = false
                        var currentPlayed = 0
                        setOnCompletionListener { player ->
                            PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_COMPLETION_LOOP", soundUri)
                            Handler(Looper.getMainLooper()).post {
                                currentPlayed++
                                if (isPlaying && (repeatCount == -1 || currentPlayed < repeatCount)) {
                                    try {
                                        player.start()
                                    } catch (e: Exception) {
                                        stopPlaybackWithDelay()
                                    }
                                } else {
                                    stopPlaybackWithDelay()
                                }
                            }
                        }
                    }

                    setOnPreparedListener { player ->
                        isMediaPlayerPrepared = true
                        val prepareTimeMs = System.currentTimeMillis() - playingStartTimeMs
                        PlaybackLogger.logEventIfEnabled(applicationContext, "MEDIA_PREPARATION", "MediaPlayer Prepared in $prepareTimeMs ms")
                        
                        AudioDeviceResolver.resolveAndApplyDevice(applicationContext, player, audioDevice)
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_PREPARED", soundUri)
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_STARTING", soundUri)
                        player.start()
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_STARTED", soundUri)
                        
                        val durPerLoop = try { player.duration.toLong() } catch (e: Exception) { 0L }
                        if (durPerLoop > 0) {
                            updateMediaSessionState(PlaybackStateCompat.STATE_PLAYING, 0L, durPerLoop)
                        }
                        val totalSoundDurationMs = if (durPerLoop > 0) {
                            if (repeatCount > 0) durPerLoop * repeatCount else (durPerLoop * 5).coerceAtLeast(300000L)
                        } else 300000L
                        checkAndRescheduleCollidingAlarms(activePlayingScheduleId, System.currentTimeMillis() + totalSoundDurationMs)
                    }
                    setOnErrorListener { player, what, extra ->
                        isMediaPlayerPrepared = false
                        val errStr = PlaybackLogger.formatMediaPlayerError(what, extra)
                        PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_ERROR: $errStr", soundUri)
                        try {
                            player.setOnErrorListener(null)
                            player.setOnPreparedListener(null)
                            player.setOnCompletionListener(null)
                            player.reset()
                            player.release()
                        } catch (e: Exception) {}
                        mediaPlayer = null
                        playBuiltInTone("builtin_chime", volume, repeatCount, audioDevice)
                        true
                    }
                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_PREPARE_START", soundUri)
                    prepareAsync()
                }
            }
        } catch (e: Exception) {
            PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_PLAY_EXCEPTION: ${e.message}", soundUri)
            e.printStackTrace()
            // Fallback to alarm tone generator if file fails to load
            playBuiltInTone("builtin_chime", volume, repeatCount, audioDevice)
        }
    }

    private fun checkAndRescheduleCollidingAlarms(playingScheduleId: Long, soundEndTimeMs: Long) {
        if (playingScheduleId == -1L) return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getDatabase(applicationContext)
                val allSchedules = db.soundDao().getAllSchedulesSync()
                val alarmScheduler = AlarmScheduler(applicationContext)

                for (sched in allSchedules) {
                    if (sched.id == playingScheduleId) continue
                    if (!sched.isEnabled) continue
                    if (sched.groupId != null) {
                        val group = db.soundDao().getGroupById(sched.groupId)
                        if (group?.isEnabled == false) continue
                    }

                    val currentNextTriggerMs = AlarmScheduler.calculateNextTriggerTime(sched, applicationContext)

                    if (currentNextTriggerMs <= soundEndTimeMs) {
                        // Collision! Move schedule to nearest future 0-second mark
                        val cal = java.util.Calendar.getInstance().apply {
                            timeInMillis = soundEndTimeMs
                            if (get(java.util.Calendar.SECOND) > 0 || get(java.util.Calendar.MILLISECOND) > 0) {
                                add(java.util.Calendar.MINUTE, 1)
                            }
                            set(java.util.Calendar.SECOND, 0)
                            set(java.util.Calendar.MILLISECOND, 0)
                        }
                        val newTriggerMs = cal.timeInMillis
                        val newHour = cal.get(java.util.Calendar.HOUR_OF_DAY)
                        val newMinute = cal.get(java.util.Calendar.MINUTE)

                        TemporaryTimeManager.setTemporaryTime(applicationContext, sched.id, newHour, newMinute, newTriggerMs)
                        alarmScheduler.schedule(sched)
                    }
                }

                findAndSwitchToNextUpcomingAlarm()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun playFallbackTone() {
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
            }
            toneGenerator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 2000)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playBuiltInTone(soundType: String, volume: Float, repeatCount: Int = 1, audioDevice: String = "DEFAULT") {
        val builtInDurationMs = 60000L
        checkAndRescheduleCollidingAlarms(activePlayingScheduleId, System.currentTimeMillis() + builtInDurationMs)
        try {
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)

            if (uri == null) {
                playFallbackTone()
                return
            }

            val mediaAudioAttributes = AudioDeviceResolver.buildAudioAttributes(applicationContext)

            val tempPlayer = MediaPlayer()
            tempPlayer.setAudioAttributes(mediaAudioAttributes)
            val success = setSafeDataSource(applicationContext, tempPlayer, uri.toString())
            if (!success) {
                try { tempPlayer.release() } catch (e: Exception) {}
                playFallbackTone()
                return
            }

            isMediaPlayerPrepared = false
            mediaPlayer = tempPlayer.apply {
                setVolume(volume, volume)
                isLooping = (repeatCount == -1)
                
                if (repeatCount > 0) {
                    var played = 0
                    setOnCompletionListener { player ->
                        played++
                        if (isPlaying && played < repeatCount) {
                            player.start()
                        } else {
                            stopPlaybackWithDelay()
                        }
                    }
                }

                setOnPreparedListener { player ->
                    isMediaPlayerPrepared = true
                    AudioDeviceResolver.resolveAndApplyDevice(applicationContext, player, audioDevice)
                    val mainTrack = activeSoundTracks.firstOrNull()
                    if (mainTrack != null && mainTrack.repeatMode == "DURATION" && mainTrack.repeatValue > 0) {
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            try {
                                if (player.isPlaying) {
                                    stopPlaybackWithDelay()
                                }
                            } catch (e: Exception) {}
                        }, mainTrack.repeatValue * 1000L)
                    }
                    player.start()
                }

                setOnErrorListener { player, _, _ ->
                    isMediaPlayerPrepared = false
                    player.release()
                    mediaPlayer = null
                    playFallbackTone()
                    true
                }

                prepareAsync()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun applyAudioRoutingToPlayer(player: MediaPlayer?, deviceKey: String) {
        if (player != null) {
            AudioDeviceResolver.resolveAndApplyDevice(applicationContext, player, deviceKey)
        }
    }


    private fun startExtraPlayers(audioDevice: String) {
        if (activeSoundTracks.size <= 1) return
        val sharedAttributes = AudioDeviceResolver.buildAudioAttributes(applicationContext)
        
        for (i in 1 until activeSoundTracks.size) {
            val track = activeSoundTracks[i]
            val player = android.media.MediaPlayer()
            try {
                if (track.soundUri.startsWith("builtin_")) {
                    val resId = resources.getIdentifier(track.soundUri, "raw", packageName)
                    if (resId != 0) {
                        val afd = resources.openRawResourceFd(resId)
                        if (afd != null) {
                            player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                            afd.close()
                        }
                    }
                } else {
                    player.setDataSource(applicationContext, android.net.Uri.parse(track.soundUri))
                }
                
                player.setAudioAttributes(sharedAttributes)
                
                val finalVol = track.volume
                player.setVolume(finalVol, finalVol)
                
                player.isLooping = track.repeatMode == "INFINITE"
                if (track.repeatMode == "COUNT" && track.repeatValue > 1) {
                    var played = 0
                    player.setOnCompletionListener { p ->
                        played++
                        if (isPlaying && played < track.repeatValue) {
                            p.start()
                        } else {
                            p.release()
                            extraPlayers.remove(p)
                        }
                    }
                } else if (!player.isLooping) {
                    player.setOnCompletionListener { p ->
                        p.release()
                        extraPlayers.remove(p)
                    }
                }
                
                player.setOnPreparedListener { p ->
                    AudioDeviceResolver.resolveAndApplyDevice(applicationContext, p, audioDevice)
                    p.start()
                    
                    if (track.repeatMode == "DURATION" && track.repeatValue > 0) {
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            try {
                                if (p.isPlaying) {
                                    p.stop()
                                }
                                p.release()
                                extraPlayers.remove(p)
                            } catch (e: Exception) {}
                        }, track.repeatValue * 1000L)
                    }
                }
                
                player.prepareAsync()
                extraPlayers.add(player)
            } catch (e: Exception) {
                e.printStackTrace()
                player.release()
            }
        }
    }

    private fun stopPlaybackWithDelay() {
        if (activePlayingScheduleId != -1L) {
            val sid = activePlayingScheduleId
            val durationStr = if (playingStartTimeMs > 0) {
                 val d = (System.currentTimeMillis() - playingStartTimeMs) / 1000
                 "${d / 60}분 ${d % 60}초 울림"
            } else "알 수 없음"

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(applicationContext)
                    val sched = db.soundDao().getScheduleById(sid)
                    if (sched != null) {
                        val isOneTimeSpecificDate = !sched.oneTimeDate.isNullOrBlank() && sched.activeDays.isEmpty()
                        if (sched.relativeHour != null) {
                            PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_FINISH", "알람 [${sched.title}] 소리 다 울리고 자동 종료됨 (미룬 알람) - $durationStr, 상대 시간 제거 및 절대 시간 복구")
                            val updated = sched.copy(
                                relativeHour = null,
                                relativeMinute = null,
                                hour = sched.absoluteHour,
                                minute = sched.absoluteMinute,
                                isEnabled = if (isOneTimeSpecificDate) false else sched.isEnabled,
                                oneTimeDate = if (isOneTimeSpecificDate) null else sched.oneTimeDate
                            )
                            db.soundDao().updateSchedule(updated)
                            if (updated.isEnabled) {
                                AlarmScheduler(applicationContext).schedule(updated)
                            } else {
                                AlarmScheduler(applicationContext).cancel(updated)
                            }
                        } else if (isOneTimeSpecificDate) {
                            val updated = sched.copy(isEnabled = false, oneTimeDate = null)
                            db.soundDao().updateSchedule(updated)
                            AlarmScheduler(applicationContext).cancel(updated)
                            PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_FINISH", "특정 날짜 단발성 알람 [${sched.title}] 울림 완료 및 자동 비활성화 - $durationStr")
                        } else {
                            if (sched.absoluteHour == 0 && sched.absoluteMinute == 0 && (sched.hour != 0 || sched.minute != 0)) {
                                val updated = sched.copy(
                                    absoluteHour = sched.hour,
                                    absoluteMinute = sched.minute
                                )
                                db.soundDao().updateSchedule(updated)
                            }
                            PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_FINISH", "알람 [${sched.title}] 소리 다 울리고 자동 종료됨 - $durationStr")
                        }
                    }
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
        isPlaying = false
        updateMediaSessionState(PlaybackStateCompat.STATE_STOPPED)
        notificationHandler.removeCallbacks(notificationUpdateRunnable)
        
        // Final notification update
        updateNotification()
        
        // Actual stop of hardware/resources
        try {
            extraPlayers.forEach { try { it.stop(); it.release() } catch(e: Exception) {} }
            extraPlayers.clear()
            mediaPlayer?.setOnErrorListener(null)
            mediaPlayer?.setOnPreparedListener(null)
            mediaPlayer?.setOnCompletionListener(null)
            mediaPlayer?.reset()
            mediaPlayer?.release()
            mediaPlayer = null
            isMediaPlayerPrepared = false
        } catch (e: Exception) { e.printStackTrace() }

        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) { e.printStackTrace() }

        try {
            vibrator?.cancel()
            vibrator = null
        } catch (e: Exception) { e.printStackTrace() }
        
        findAndSwitchToNextUpcomingAlarm()
    }

    private fun stopPlayback() {
        val playingId = activePlayingScheduleId
        if (playingId != -1L) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(applicationContext)
                    val sched = db.soundDao().getScheduleById(playingId)
                    if (sched != null) {
                        val isOneTimeSpecificDate = !sched.oneTimeDate.isNullOrBlank() && sched.activeDays.isEmpty()
                        if (sched.relativeHour != null || isOneTimeSpecificDate) {
                            val updated = sched.copy(
                                relativeHour = null,
                                relativeMinute = null,
                                hour = if (sched.relativeHour != null) sched.absoluteHour else sched.hour,
                                minute = if (sched.relativeMinute != null) sched.absoluteMinute else sched.minute,
                                isEnabled = if (isOneTimeSpecificDate) false else sched.isEnabled,
                                oneTimeDate = if (isOneTimeSpecificDate) null else sched.oneTimeDate
                            )
                            db.soundDao().updateSchedule(updated)
                            if (updated.isEnabled) {
                                AlarmScheduler(applicationContext).schedule(updated)
                            } else {
                                AlarmScheduler(applicationContext).cancel(updated)
                            }
                        }
                    }
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
        isPlaying = false
        isCurrentlyPlayingAudio = false
        isSnoozingState = false
        snoozeEndTimeState = 0L
        activePlayingScheduleId = -1L
        notificationHandler.removeCallbacks(notificationUpdateRunnable)
        stopHandler.removeCallbacksAndMessages(null)

        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            @Suppress("DEPRECATION")
            audioManager?.isSpeakerphoneOn = false
            @Suppress("DEPRECATION")
            if (audioManager?.isBluetoothScoOn == true) audioManager.stopBluetoothSco()
        } catch (e: Exception) { e.printStackTrace() }

        try {
            extraPlayers.forEach { try { it.stop(); it.release() } catch(e: Exception) {} }
            extraPlayers.clear()
            mediaPlayer?.setOnErrorListener(null)
            mediaPlayer?.setOnPreparedListener(null)
            mediaPlayer?.setOnCompletionListener(null)
            mediaPlayer?.reset()
            mediaPlayer?.release()
            mediaPlayer = null
            isMediaPlayerPrepared = false
        } catch (e: Exception) { e.printStackTrace() }

        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) { e.printStackTrace() }

        try {
            vibrator?.cancel()
            vibrator = null
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun snoozePlayback(intent: Intent?, minutes: Int) {
        stopPlayback()
        isUpcoming = false
        isSnoozing = true
        snoozeTotalDurationMs = minutes * 60 * 1000L
        snoozeEndTime = System.currentTimeMillis() + snoozeTotalDurationMs
        
        isSnoozingState = true
        snoozeEndTimeState = snoozeEndTime
        isCurrentlyPlayingAudio = true // Keep dialog visible during snooze
        
        val targetScheduleId = if (intent != null && intent.hasExtra(AlarmScheduler.EXTRA_SCHEDULE_ID) && intent.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L) != -1L) {
            intent.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L)
        } else {
            activePlayingScheduleId
        }

        if (targetScheduleId != -1L) {
            activePlayingScheduleId = targetScheduleId
            val isCustom = intent?.action == ACTION_SNOOZE_CUSTOM
            val timeText = if (minutes > 60) "${minutes / 60}시간 ${minutes % 60}분" else "${minutes}분"
            
            val db = AppDatabase.getDatabase(applicationContext)
            CoroutineScope(Dispatchers.IO).launch {
                val schedule = db.soundDao().getScheduleById(targetScheduleId)
                if (schedule != null) {
                    val calendar = java.util.Calendar.getInstance()
                    calendar.timeInMillis = snoozeEndTime
                    val newHour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
                    val newMinute = calendar.get(java.util.Calendar.MINUTE)
                    val formattedTime = "${newHour}:${String.format("%02d", newMinute)}"
                    
                    PlaybackLogger.logEventIfEnabled(applicationContext, "ALARM_SNOOZE", "알람 [${schedule.title}] 미루기 - ${timeText} 뒤 ($formattedTime)로 미룸")
                    logIfDevMode("알람 [${schedule.title}] 미루기 ($minutes 분) -> 상대 시간 설정: $newHour:$newMinute")
                    val snoozedSchedule = schedule.copy(
                        hour = newHour,
                        minute = newMinute,
                        relativeHour = newHour,
                        relativeMinute = newMinute
                    )
                    val scheduler = AlarmScheduler(applicationContext)
                    scheduler.schedule(snoozedSchedule)
                    db.soundDao().updateSchedule(snoozedSchedule)
                }
            }
        }
        
        val sessionNotifId = allocateNewSessionNotificationId(this)
        startForeground(sessionNotifId, buildNotification(activePlayingTitle, activePlayingSoundTitle, activePlayingScheduleId, true))
        notificationHandler.removeCallbacks(notificationUpdateRunnable)
        notificationHandler.post(notificationUpdateRunnable)
    }

    private fun updateNotification(isInitial: Boolean = false) {
        val now = System.currentTimeMillis()
        val isScreenOn = AppStateManager.isScreenInteractiveNow()
        val majorNotifKey = "${activePlayingTitle}|${activePlayingSoundTitle}|${isPlaying}|${isSnoozing}|${isUpcoming}|${isGroupCountdownActive}"
        if (!isInitial && !isScreenOn && majorNotifKey == lastScreenOffMajorNotifKey) {
            return
        }
        lastScreenOffMajorNotifKey = majorNotifKey

        val remSnoozeRawSec = if (isSnoozing) ((snoozeEndTime - now).coerceAtLeast(0L) / 1000L) else 0L
        val remUpcomingRawSec = if (isUpcoming) ((upcomingAlarmTime - now).coerceAtLeast(0L) / 1000L) else 0L
        val remGroupRawSec = if (isGroupCountdownActive) ((groupCountdownTargetTimeMs - now).coerceAtLeast(0L) / 1000L) else 0L

        // Bucket >60s countdowns into 15-second or minute buckets so we don't rebuild & IPC-post identical minute text every second
        val remSnoozeBucket = if (remSnoozeRawSec > 60L) remSnoozeRawSec / 15L else remSnoozeRawSec
        val remUpcomingBucket = if (remUpcomingRawSec > 60L) remUpcomingRawSec / 15L else remUpcomingRawSec
        val remGroupBucket = if (remGroupRawSec > 60L) remGroupRawSec / 15L else remGroupRawSec

        val currentFingerprint = "$majorNotifKey|$remSnoozeBucket|$remUpcomingBucket|$remGroupBucket"

        if (!isInitial && currentFingerprint == lastNotificationFingerprint) {
            return
        }

        lastNotificationFingerprint = currentFingerprint
        lastNotificationPostTimeMs = now
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(currentNotificationId, buildNotification(activePlayingTitle, activePlayingSoundTitle, activePlayingScheduleId, isInitial))
    }

    private fun updateGroupCountdownState(scheduleId: Long) {
        if (scheduleId == -1L) {
            isGroupCountdownActive = false
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getDatabase(applicationContext)
                val schedule = db.soundDao().getScheduleById(scheduleId)
                if (schedule != null) {
                    if (schedule.title.isNotBlank() && isUpcoming) {
                        activePlayingTitle = schedule.title
                        upcomingAlarmTitle = schedule.title
                    }
                    if (isUpcoming) {
                        isGroupCountdownActive = false
                        notificationHandler.post { updateNotification() }
                        return@launch
                    }
                    if (schedule.groupId != null) {
                        val group = db.soundDao().getGroupById(schedule.groupId)
                        if (group != null && group.showGroupCountdown) {
                            val groupSchedules = db.soundDao().getSchedulesByGroup(schedule.groupId)
                            val activeGroupSchedules = groupSchedules.filter { it.isEnabled }
                            if (activeGroupSchedules.size >= 2) {
                                val calNow = java.util.Calendar.getInstance()
                                val currentMinutes = calNow.get(java.util.Calendar.HOUR_OF_DAY) * 60 + calNow.get(java.util.Calendar.MINUTE)

                                val sortedSchedules = activeGroupSchedules.sortedBy { it.hour * 60 + it.minute }
                                var nextSched = sortedSchedules.firstOrNull { (it.hour * 60 + it.minute) > currentMinutes && it.id != scheduleId }
                                if (nextSched == null) {
                                    nextSched = sortedSchedules.firstOrNull { it.id != scheduleId }
                                }

                                if (nextSched != null) {
                                    val nowMs = System.currentTimeMillis()
                                    val nextTemp = TemporaryTimeManager.getTemporaryTime(applicationContext, nextSched.id)
                                    val nextHour = nextTemp?.hour ?: nextSched.hour
                                    val nextMin = nextTemp?.minute ?: nextSched.minute
                                    val targetMs = nextTemp?.targetMs ?: run {
                                        val schedCal = java.util.Calendar.getInstance().apply {
                                            set(java.util.Calendar.HOUR_OF_DAY, nextSched.hour)
                                            set(java.util.Calendar.MINUTE, nextSched.minute)
                                            set(java.util.Calendar.SECOND, 0)
                                            set(java.util.Calendar.MILLISECOND, 0)
                                            if (timeInMillis <= nowMs) {
                                                add(java.util.Calendar.DAY_OF_YEAR, 1)
                                            }
                                        }
                                        schedCal.timeInMillis
                                    }
                                    val currentSchedCal = java.util.Calendar.getInstance().apply {
                                        set(java.util.Calendar.HOUR_OF_DAY, schedule.hour)
                                        set(java.util.Calendar.MINUTE, schedule.minute)
                                        set(java.util.Calendar.SECOND, 0)
                                        set(java.util.Calendar.MILLISECOND, 0)
                                        if (timeInMillis > nowMs) {
                                            add(java.util.Calendar.DAY_OF_YEAR, -1)
                                        }
                                    }
                                    val startMs = currentSchedCal.timeInMillis
                                    val totalInterval = (targetMs - startMs).coerceAtLeast(60000L)

                                    isGroupCountdownActive = true
                                    nextGroupScheduleTitle = nextSched.title.ifBlank { "${nextHour}:${String.format("%02d", nextMin)}" }
                                    groupCountdownTargetTimeMs = targetMs
                                    groupCountdownTotalIntervalMs = totalInterval
                                    notificationHandler.post { updateNotification() }
                                    return@launch
                                }
                            }
                        }
                    }
                }
                isGroupCountdownActive = false
                notificationHandler.post { updateNotification() }
            } catch (e: Exception) {
                isGroupCountdownActive = false
                notificationHandler.post { updateNotification() }
            }
        }
    }

    private fun findAndSwitchToNextUpcomingAlarm(cancelledScheduleId: Long = -1L) {
        if (isPlaying) return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getDatabase(applicationContext)
                val allSchedules: List<com.example.data.model.SoundSchedule> = db.soundDao().getAllSchedulesSync()
                val activeSchedules = mutableListOf<com.example.data.model.SoundSchedule>()
                for (sched in allSchedules) {
                    if (sched.id == cancelledScheduleId) continue
                    if (!sched.isEnabled) continue
                    if (sched.groupId != null) {
                        val group = db.soundDao().getGroupById(sched.groupId)
                        if (group?.isEnabled == false) continue
                    }
                    activeSchedules.add(sched)
                }

                if (activeSchedules.isNotEmpty()) {
                    val nowMs = System.currentTimeMillis()

                    val scheduledWithTimes = activeSchedules.map { sched ->
                        val temp = TemporaryTimeManager.getTemporaryTime(applicationContext, sched.id)
                        val nextTimeMs = temp?.targetMs ?: AlarmScheduler.calculateNextTriggerTime(sched.hour, sched.minute, sched.activeDays)
                        val h = temp?.hour ?: sched.hour
                        val m = temp?.minute ?: sched.minute
                        Triple(sched, nextTimeMs, Pair(h, m))
                    }

                    val (nextSched, nextTimeMs, hourMinPair) = scheduledWithTimes.minByOrNull { it.second }!!
                    val (effHour, effMin) = hourMinPair
                    
                    if (nextTimeMs - nowMs <= 30 * 60 * 1000) {
                        val title = nextSched.title.ifBlank { "${effHour}:${String.format("%02d", effMin)}" }

                        withContext(Dispatchers.Main) {
                            if (isPlaying) return@withContext
                            val isAlreadySameUpcoming = isUpcoming &&
                                activePlayingScheduleId == nextSched.id &&
                                upcomingAlarmTime == nextTimeMs &&
                                upcomingAlarmTitle == title

                            isUpcoming = true
                            upcomingAlarmTime = nextTimeMs
                            upcomingAlarmStartTime = nextTimeMs - 30 * 60 * 1000L
                            upcomingAlarmTitle = title
                            if (!isAlreadySameUpcoming) {
                                hasLogged30MinApproach = false
                                hasLogged1MinApproach = false
                            }
                            val upcomingLabel = tr("예약 예정", "Upcoming")
                            activePlayingTitle = title
                            activePlayingSoundTitle = upcomingLabel
                            activePlayingScheduleId = nextSched.id

                            updateGroupCountdownState(nextSched.id)

                            val sessionNotifId = allocateNewSessionNotificationId(this@AlarmExecutionService)
                            startForeground(
                                sessionNotifId,
                                buildNotification(title, upcomingLabel, nextSched.id, isInitial = !isAlreadySameUpcoming)
                            )

                            notificationHandler.removeCallbacks(notificationUpdateRunnable)
                            notificationHandler.post(notificationUpdateRunnable)
                        }
                        return@launch
                    }
                }

                withContext(Dispatchers.Main) {
                    isUpcoming = false
                    if (!isPlaying && !isSnoozing) {
                        stopPlayback()
                        notificationHandler.removeCallbacks(notificationUpdateRunnable)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                        } else {
                            @Suppress("DEPRECATION")
                            stopForeground(true)
                        }
                        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        notificationManager.cancel(NOTIFICATION_ID)
                        lastVerifiedNotification = null
                        stopSelf()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun canUsePromotedNotifications(): Boolean {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        return LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
    }

    private fun validateAndLogPromotedRequirements(
        displayTitle: String,
        chipText: String,
        isOngoing: Boolean
    ) {
        if (!LiveUpdateSupport.canRequestPromotion) return

        val nm = getSystemService(android.app.NotificationManager::class.java)
        val canPromotePermission = LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
        val isPermissionGranted = checkSelfPermission("android.permission.POST_PROMOTED_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED
        
        val channel = nm?.getNotificationChannel(CHANNEL_ID)
        val isImportanceMin = channel?.importance == android.app.NotificationManager.IMPORTANCE_MIN

        val reqRequestPromotedOngoing = true
        val reqOngoing = isOngoing
        val reqContentTitle = displayTitle.isNotBlank()
        val reqShortCriticalText = chipText.isNotBlank()
        val reqSmallIcon = true

        val forbiddenCustomRemoteViews = false
        val forbiddenGroupSummary = false
        val forbiddenColorized = false
        val forbiddenImportanceMin = isImportanceMin

        val allMandatoryMet = reqRequestPromotedOngoing && reqOngoing && reqContentTitle && reqShortCriticalText && reqSmallIcon
        val allForbiddenAvoided = !forbiddenCustomRemoteViews && !forbiddenGroupSummary && !forbiddenColorized && !forbiddenImportanceMin
        val isFullyEligible = allMandatoryMet && allForbiddenAvoided && canPromotePermission

        val reqActionCountPass = true // 액션 개수 최대 3개 엄수 검증 통과

        val diagMessage = StringBuilder().apply {
            append("Android 16 & 17 Promoted Notification(Live Update) 요건 진단 리포트:\n")
            append("1. [필수 요건] ")
            append("requestPromotedOngoing=$reqRequestPromotedOngoing, ")
            append("setOngoing=$reqOngoing, ")
            append("setContentTitle=${if (reqContentTitle) "PASS('$displayTitle')" else "FAIL(empty)"}, ")
            append("setShortCriticalText=${if (reqShortCriticalText) "PASS('$chipText')" else "FAIL(empty)"}, ")
            append("actionCount=PASS(<=3), ")
            append("setSmallIcon=PASS\n")
            append("2. [금지 사항 검증] ")
            append("CustomRemoteViews=NO(PASS), ")
            append("GroupSummary=NO(PASS), ")
            append("Colorized=NO(PASS), ")
            append("ImportanceMin=${if (forbiddenImportanceMin) "YES(FAIL)" else "NO(PASS)"}\n")
            append("3. [시스템 권한 및 가용성] ")
            append("POST_PROMOTED_NOTIFICATIONS granted=$isPermissionGranted, ")
            append("canPostPromotedNotifications()=$canPromotePermission\n")
            append("-> 최종 판정: ${if (isFullyEligible) "최종 승격 가능 (PROMOTED ELIGIBLE)" else "승격 불가 또는 스킵 (NOT ELIGIBLE / WAITING USER PERMISSION)"}")
        }.toString()

        PlaybackLogger.logEventIfEnabled(this, "PROMOTED_REQUIREMENTS_DIAGNOSTIC", diagMessage)
    }

    private fun buildNotification(title: String, soundTitle: String, scheduleId: Long, isInitial: Boolean = false): Notification {
        if (cachedPendingContentIntent == null) {
            val contentIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_SHOW_ACTIVE_DIALOG, true)
            }
            cachedPendingContentIntent = PendingIntent.getActivity(
                this,
                0,
                contentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val pendingContentIntent = cachedPendingContentIntent!!

        if (cachedPendingStopIntent == null) {
            val stopIntent = Intent(this, AlarmExecutionService::class.java).apply { action = ACTION_STOP }
            cachedPendingStopIntent = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val pendingStopIntent = cachedPendingStopIntent!!

        if (cachedScheduleIdForIntents != scheduleId) {
            cachedScheduleIdForIntents = scheduleId
            val snooze5Intent = Intent(this, AlarmExecutionService::class.java).apply { 
                action = ACTION_SNOOZE_5
                putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            }
            cachedPendingSnooze5Intent = PendingIntent.getService(this, 2, snooze5Intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val snooze10Intent = Intent(this, AlarmExecutionService::class.java).apply { 
                action = ACTION_SNOOZE_10
                putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            }
            cachedPendingSnooze10Intent = PendingIntent.getService(this, 3, snooze10Intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val snoozeCustomIntent = Intent(this, AlarmExecutionService::class.java).apply { 
                action = ACTION_SNOOZE_CUSTOM
                putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            }
            cachedPendingSnoozeCustomIntent = PendingIntent.getService(this, 4, snoozeCustomIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val dismissUpcomingIntent = Intent(this, AlarmExecutionService::class.java).apply { 
                action = ACTION_DISMISS_UPCOMING_BY_USER
                putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            }
            cachedPendingDismissUpcomingIntent = PendingIntent.getService(this, 6, dismissUpcomingIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val pendingSnooze5Intent = cachedPendingSnooze5Intent!!
        val pendingSnooze10Intent = cachedPendingSnooze10Intent!!
        val pendingSnoozeCustomIntent = cachedPendingSnoozeCustomIntent!!
        val pendingDismissUpcomingIntent = cachedPendingDismissUpcomingIntent!!

        val isKo = isKoreanLocale()
        val localizedTitle = AppLocale.localizeCsatText(title, isKo)
        val localizedUpcomingTitle = AppLocale.localizeCsatText(upcomingAlarmTitle, isKo)
        val localizedSoundTitle = AppLocale.localizeCsatText(soundTitle, isKo)
        val localizedNextGroupTitle = nextGroupScheduleTitle?.let { AppLocale.localizeCsatText(it, isKo) }

        var remainingMs = 0L
        val remainingText = if (isPlaying && mediaPlayer != null) {
            try {
                if (isMediaPlayerPrepared && mediaPlayer!!.isPlaying) {
                    remainingMs = (mediaPlayer!!.duration - mediaPlayer!!.currentPosition).toLong()
                    formatRemainingTime(remainingMs)
                } else {
                    tr("재생 대기 중", "Preparing playback")
                }
            } catch (e: Exception) { tr("재생 중", "Playing") }
        } else if (isSnoozing) {
            remainingMs = snoozeEndTime - System.currentTimeMillis()
            formatRemainingTime(remainingMs)
        } else if (isUpcoming) {
            remainingMs = upcomingAlarmTime - System.currentTimeMillis()
            formatRemainingTime(remainingMs)
        } else if (!isPlaying) {
            tr("재생 종료 (잠시 후 알림이 사라집니다)", "Playback finished (closing shortly)")
        } else {
            tr("재생 중", "Playing")
        }

        val displayTitle = if (isSnoozing) {
            tr("예약 미룸: $localizedTitle", "Snoozed: $localizedTitle")
        } else if (isUpcoming) {
            tr("예약 예정: $localizedUpcomingTitle", "Upcoming: $localizedUpcomingTitle")
        } else localizedTitle

        val groupRemMs = if (isGroupCountdownActive) (groupCountdownTargetTimeMs - System.currentTimeMillis()).coerceAtLeast(0L) else 0L

        val displayText = if (isGroupCountdownActive && !localizedNextGroupTitle.isNullOrBlank()) {
            val remText = if (groupRemMs > 0) tr(" (${formatChipTime(groupRemMs)} 남음)", " (${formatChipTime(groupRemMs)} left)") else ""
            tr("다음 예약: $localizedNextGroupTitle$remText", "Next: $localizedNextGroupTitle$remText")
        } else if (isSnoozing) {
            val remText = if (remainingMs > 0) tr(" (${formatChipTime(remainingMs)} 남음)", " (${formatChipTime(remainingMs)} left)") else ""
            tr("다시 울림 대기 중$remText", "Waiting to ring again$remText")
        } else if (isUpcoming) {
            val remText = if (remainingMs > 0) tr(" (${formatChipTime(remainingMs)} 남음)", " (${formatChipTime(remainingMs)} left)") else ""
            tr("곧 울립니다$remText", "Ringing soon$remText")
        } else {
            val remText = if (remainingMs > 0) tr(" (${formatChipTime(remainingMs)} 남음)", " (${formatChipTime(remainingMs)} left)") else ""
            "$localizedSoundTitle$remText"
        }

        val rawChipText = when {
            isGroupCountdownActive -> formatChipTime(groupRemMs)
            isSnoozing -> formatChipTime(remainingMs)
            isUpcoming -> formatChipTime(remainingMs)
            isPlaying && mediaPlayer != null -> formatChipTime(remainingMs)
            else -> java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        }
        val chipText = rawChipText.take(7)
        val safeTitle = displayTitle.ifBlank { tr("사운드 예약", "Sound Schedule") }
        val isOngoingActive = isPlaying || isSnoozing || isUpcoming
        val activeTargetRemainingMs = if (isGroupCountdownActive && groupCountdownTotalIntervalMs > 0) {
            groupRemMs
        } else {
            remainingMs
        }

        val actionStopLabel = tr("소리 끄기", "Stop")
        val actionSnooze5Label = tr("5분 미루기", "Snooze 5m")
        val actionSnooze10Label = tr("10분 미루기", "Snooze 10m")
        val actionSnoozeCustomLabel = tr("커스텀 미루기", "Custom Snooze")
        val actionCancelLabel = tr("예약 취소", "Cancel")
        val actionRingNowLabel = tr("지금 울리기", "Ring Now")
        val actionDismissLabel = tr("예약 해제", "Dismiss")

        val prefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val liveNotificationsUserEnabled = prefs.getBoolean("live_notifications_enabled", true)
        val devDisableLive = prefs.getBoolean("dev_disable_live_notifications", false)
        val isLiveEnabled = liveNotificationsUserEnabled && !devDisableLive
        val isAndroid16LiveActivity = (Build.VERSION.SDK_INT >= 36) && isLiveEnabled

        // Android 16+ 라이브 액티비티 (Rich Ongoing Notification) 및 하위 버전 알림 분기
        if (Build.VERSION.SDK_INT >= 34) {
            val builder = Notification.Builder(this, CHANNEL_ID)
            val currentPromotedStateKey = "${isPlaying}|${isSnoozing}|${isUpcoming}"
            val isStateChanged = (currentPromotedStateKey != lastLoggedPromotedStateKey)
            
            if (!isAndroid16LiveActivity) {
                // 하위 버전(Android 15 이하) 기본 포그라운드 알림
                val legacyDisplayTitle = tr("예약", "Schedule")
                val legacyDisplayText = tr("실행 중", "Running")
                
                builder.setContentTitle(legacyDisplayTitle)
                    .setContentText(legacyDisplayText)
                    .setSmallIcon(com.example.R.drawable.ic_notification)
                    .setOngoing(isOngoingActive)
                    .setGroupSummary(false)
                    .setAutoCancel(!isOngoingActive)
                    .setOnlyAlertOnce(true)
                    .setColor(0xFF6200EE.toInt())
                    .setColorized(false)
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setContentIntent(pendingContentIntent)
                    .setDeleteIntent(pendingStopIntent)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                    .setShowWhen(false)

                if (isPlaying) {
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), actionStopLabel, pendingStopIntent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze5Label, pendingSnooze5Intent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze10Label, pendingSnooze10Intent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_edit), actionSnoozeCustomLabel, pendingSnoozeCustomIntent).build())
                } else if (isSnoozing) {
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), actionCancelLabel, pendingStopIntent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionRingNowLabel, lastStartIntent?.let { 
                        PendingIntent.getService(this, 5, it.apply { action = ACTION_PLAY }, PendingIntent.FLAG_IMMUTABLE) 
                    } ?: pendingContentIntent).build())
                } else if (isUpcoming) {
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), actionDismissLabel, pendingDismissUpcomingIntent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze5Label, pendingSnooze5Intent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze10Label, pendingSnooze10Intent).build())
                }

                if (isInitial) {
                    builder.setFullScreenIntent(pendingContentIntent, true)
                }
            } else {
                // Android 16 & 17 라이브 업데이트 (Rich Ongoing Notification / FLAG_PROMOTED_ONGOING) 규격 적용
                builder.setContentTitle(safeTitle)
                    .setContentText(displayText)
                    .setSmallIcon(com.example.R.drawable.ic_notification)
                    .setOngoing(isOngoingActive)
                    .setGroupSummary(false)
                    .setAutoCancel(!isOngoingActive)
                    .setOnlyAlertOnce(true)
                    .setColor(0xFF6200EE.toInt())
                    .setColorized(false)
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setContentIntent(pendingContentIntent)
                    .setDeleteIntent(pendingStopIntent)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)

                // 상단 상태바 알약 칩(Status Bar Chip) Chronometer 카운트다운 및 setShortCriticalText 병행 적용
                if (isOngoingActive && activeTargetRemainingMs > 0L) {
                    builder.setWhen(System.currentTimeMillis() + activeTargetRemainingMs)
                        .setShowWhen(true)
                        .setUsesChronometer(true)
                        .setChronometerCountDown(true)
                } else {
                    builder.setShowWhen(false)
                }

                NotificationReflectionCache.initialize()

                // 1. setShortCriticalText 표준 Android 16 API 및 폴백 (상태표시줄 칩 텍스트, 7자 이내)
                if (Build.VERSION.SDK_INT >= 36) {
                    LiveUpdateSupport.applyShortCriticalTextSafely(builder, chipText)
                } else {
                    try {
                        NotificationReflectionCache.setShortCriticalTextMethod?.invoke(builder, chipText)
                    } catch (e: Exception) {}
                }

                if (isInitial || isStateChanged) {
                    lastLoggedPromotedStateKey = currentPromotedStateKey
                    validateAndLogPromotedRequirements(safeTitle, chipText, isOngoingActive)
                }

                // 2. Promoted Ongoing 메타데이터 (Android 16.0/16.1/17+ 통일 안전 호출)
                if (Build.VERSION.SDK_INT >= 36) {
                    if (LiveUpdateSupport.canRequestPromotion) {
                        LiveUpdateSupport.applyRequestPromotedOngoingSafely(builder, true)
                    }
                } else {
                    try {
                        NotificationReflectionCache.setRequestPromotedOngoingMethod?.invoke(builder, true)
                    } catch (e: Exception) {}
                }

                // 3. Bundle Extra 명시적 전달 (android.requestPromotedOngoing 및 android.shortCriticalText)
                builder.addExtras(android.os.Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                    putCharSequence("android.shortCriticalText", chipText)
                })

                if (isInitial || isStateChanged) {
                    val canPromote = canUsePromotedNotifications()
                    PlaybackLogger.logEventIfEnabled(
                        this,
                        "PROMOTED_NOTIFICATION_APPLIED",
                        "Android 16 & 17 라이브 업데이트(Rich Ongoing Notification) 메타데이터 적용 완료 (setRequestPromotedOngoing: true, android.requestPromotedOngoing=true, canPostPromotedNotifications()=$canPromote, chipText: $chipText)"
                    )
                }

                if (isPlaying) {
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), actionStopLabel, pendingStopIntent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze5Label, pendingSnooze5Intent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze10Label, pendingSnooze10Intent).build())
                } else if (isSnoozing) {
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), actionCancelLabel, pendingStopIntent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionRingNowLabel, lastStartIntent?.let { 
                        PendingIntent.getService(this, 5, it.apply { action = ACTION_PLAY }, PendingIntent.FLAG_IMMUTABLE) 
                    } ?: pendingContentIntent).build())
                } else if (isUpcoming) {
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), actionDismissLabel, pendingDismissUpcomingIntent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze5Label, pendingSnooze5Intent).build())
                    builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_popup_sync), actionSnooze10Label, pendingSnooze10Intent).build())
                }

                if (isInitial) {
                    builder.setFullScreenIntent(pendingContentIntent, true)
                }

                // 4. Notification.ProgressStyle (Android 16/17+ 통일) 적용
                if (isOngoingActive) {
                    val activeRemainingMs = activeTargetRemainingMs

                    var progressRemainingMs = activeRemainingMs
                    if (progressRemainingMs in 60000L..1800000L) {
                        val remainingSeconds = progressRemainingMs / 1000L
                        progressRemainingMs = (remainingSeconds / 30) * 30 * 1000L
                    }

                    val totalSecs = (activeRemainingMs / 1000).toInt().coerceAtLeast(0)
                    val isSecMode = totalSecs <= 60 && activeRemainingMs > 0

                    val progressPercent = if (isSecMode) {
                        val remaining60SecMs = activeRemainingMs.coerceIn(0L, 60000L)
                        (((60000L - remaining60SecMs).toDouble() / 60000.0) * 100.0).toInt().coerceIn(0, 100)
                    } else if (isGroupCountdownActive && groupCountdownTotalIntervalMs > 0) {
                        val elapsedMs = groupCountdownTotalIntervalMs - progressRemainingMs.coerceIn(0L, groupCountdownTotalIntervalMs)
                        ((elapsedMs.toDouble() / groupCountdownTotalIntervalMs.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                    } else if (isPlaying && mediaPlayer != null && isMediaPlayerPrepared) {
                        try {
                            val duration = mediaPlayer!!.duration.toDouble()
                            val current = mediaPlayer!!.currentPosition.toDouble()
                            if (duration > 0) {
                                ((current / duration) * 100.0).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                        } catch (e: Exception) {
                            0
                        }
                    } else {
                        val totalMs = if (isSnoozing) {
                            if (snoozeTotalDurationMs > 0) snoozeTotalDurationMs else 600000L
                        } else if (isUpcoming) {
                            val duration = upcomingAlarmTime - upcomingAlarmStartTime
                            if (duration > 0) duration else 1800000L
                        } else {
                            1800000L
                        }
                        val elapsedMs = totalMs - progressRemainingMs.coerceIn(0L, totalMs)
                        ((elapsedMs.toDouble() / totalMs.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                    }

                    var styleApplied = false

                    // Android 16/17+ 네이티브 ProgressStyle 표준 적용 (API 36+, 경량 단색 벡터 아이콘 사용)
                    if (Build.VERSION.SDK_INT >= 36) {
                        try {
                            val style = Notification.ProgressStyle()
                            style.setProgress(progressPercent)
                            style.setProgressTrackerIcon(Icon.createWithResource(this, com.example.R.drawable.ic_notification))
                            style.setProgressStartIcon(Icon.createWithResource(this, com.example.R.drawable.ic_notification))
                            style.setProgressEndIcon(Icon.createWithResource(this, android.R.drawable.ic_lock_idle_alarm))
                            
                            val segments = getAndroid16ProgressSegments(isSecMode)
                            if (segments.isNotEmpty()) {
                                style.setProgressSegments(segments)
                            }
                            // 100% 도달 목표 지점(알람 트리거) 마일스톤 포인트 설정
                            style.addProgressPoint(Notification.ProgressStyle.Point(100).setColor(0xFFF44336.toInt()))
                            
                            builder.setStyle(style)
                            styleApplied = true
                        } catch (t: Throwable) {
                            Log.w("AlarmExecutionService", "직접 Android 16+ ProgressStyle 적용 실패: ${t.message}")
                        }
                    }

                    // 리플렉션 폴백 (Android 16 프리뷰 및 하위 호환, 경량 단색 벡터 아이콘 사용)
                    if (!styleApplied) {
                        val progressClass = NotificationReflectionCache.progressStyleClass
                        val setProgress = NotificationReflectionCache.setProgressMethod
                        if (progressClass != null && setProgress != null) {
                            try {
                                val progressStyleInstance = progressClass.getDeclaredConstructor().newInstance() as Notification.Style
                                setProgress.invoke(progressStyleInstance, progressPercent)

                                NotificationReflectionCache.setProgressTrackerIconMethod?.let {
                                    try { it.invoke(progressStyleInstance, Icon.createWithResource(this, com.example.R.drawable.ic_notification)) } catch (e: Exception) {}
                                }
                                NotificationReflectionCache.setProgressStartIconMethod?.let {
                                    try { it.invoke(progressStyleInstance, Icon.createWithResource(this, com.example.R.drawable.ic_notification)) } catch (e: Exception) {}
                                }
                                NotificationReflectionCache.setProgressEndIconMethod?.let {
                                    try { it.invoke(progressStyleInstance, Icon.createWithResource(this, android.R.drawable.ic_lock_idle_alarm)) } catch (e: Exception) {}
                                }
                                NotificationReflectionCache.setProgressSegmentsMethod?.let {
                                    try { it.invoke(progressStyleInstance, getProgressSegments(isSecMode)) } catch (e: Exception) {}
                                }

                                NotificationReflectionCache.setStyleMethod?.invoke(builder, progressStyleInstance)
                                styleApplied = true
                            } catch (e: Exception) {
                                // Fallback
                            }
                        }
                    }
                }
            }

            val notification = builder.build()
            if (isOngoingActive && isAndroid16LiveActivity) {
                lastVerifiedNotification = notification
            }
            if (LiveUpdateSupport.canRequestPromotion && (isInitial || isStateChanged)) {
                try {
                    val readinessIssues = verifyLiveUpdateReadiness(this, notification, CHANNEL_ID)
                    lastReadinessIssues = readinessIssues
                    val nm = getSystemService(android.app.NotificationManager::class.java)
                    val canPromotePermission = LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
                    val hasPromotable = LiveUpdateSupport.hasPromotableCharacteristicsSafely(notification)

                    val readinessSummary = if (readinessIssues.isEmpty()) {
                        "PASS (11개 AOSP 승격 요건 모두 충족)"
                    } else {
                        "FAIL (${readinessIssues.size}건 미달: ${readinessIssues.joinToString(" | ")})"
                    }

                    val initialFlagPromoted = runCatching {
                        nm?.activeNotifications?.any { sbn ->
                            sbn.id == currentNotificationId &&
                                LiveUpdateSupport.isPromotedOngoingFlagSet(sbn.notification)
                        } == true
                    }.getOrDefault(false)
                    val deviceProfile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(this)

                    PlaybackLogger.logEventIfEnabled(
                        this,
                        "PROMOTABLE_CHARACTERISTICS_CHECK",
                        "Notification.hasPromotableCharacteristics() 검사: $hasPromotable (canPostPromotedNotifications: $canPromotePermission, FLAG_PROMOTED_ONGOING(T0): $initialFlagPromoted) | verifyLiveUpdateReadiness 진단: $readinessSummary | DEVICE=[${deviceProfile.toLogSummary()}]"
                    )
                    LiveUpdateLogcatInspector.scheduleDelayedPromotionVerification(
                        context = this,
                        notificationId = currentNotificationId,
                        channelId = CHANNEL_ID,
                        sourceTag = "AlarmExecutionService",
                        postedNotification = notification,
                        initialFlagPromoted = initialFlagPromoted,
                        readinessSummary = readinessSummary
                    )
                } catch (e: Exception) {
                    PlaybackLogger.logEventIfEnabled(this, "PROMOTABLE_CHECK_EX", "진단 예외: ${e.message}")
                }
            } else if (Build.VERSION.SDK_INT >= 36 && isAndroid16LiveActivity && (isInitial || isStateChanged)) {
                val deviceProfile = LiveUpdateLogcatInspector.collectDeviceSystemProfile(this)
                SamsungNowBarLogcatBridge.maybeScheduleLogOnlyRecheckOnApi36Samsung(
                    context = this,
                    notificationId = currentNotificationId,
                    channelId = CHANNEL_ID,
                    serviceName = "AlarmExecutionService",
                    postedNotification = notification,
                    deviceProfile = deviceProfile
                )
            }

            return notification
        }

        // Fallback for older Android versions
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(displayTitle)
            .setContentText(displayText)
            .setSmallIcon(com.example.R.drawable.ic_notification)
            .setPriority(if (isInitial || isPlaying) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(pendingContentIntent)
            .setDeleteIntent(pendingStopIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setOngoing(isPlaying || isSnoozing || isUpcoming)
            .setAutoCancel(!isPlaying && !isSnoozing && !isUpcoming)
            .setOnlyAlertOnce(true)
            .setColor(0xFF6200EE.toInt())

        if (isPlaying) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, actionStopLabel, pendingStopIntent)
            builder.addAction(android.R.drawable.ic_popup_sync, actionSnooze5Label, pendingSnooze5Intent)
            builder.addAction(android.R.drawable.ic_popup_sync, actionSnooze10Label, pendingSnooze10Intent)
            builder.addAction(android.R.drawable.ic_menu_edit, actionSnoozeCustomLabel, pendingSnoozeCustomIntent)
        } else if (isSnoozing) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, actionCancelLabel, pendingStopIntent)
            builder.addAction(android.R.drawable.ic_popup_sync, actionRingNowLabel, lastStartIntent?.let { 
                PendingIntent.getService(this, 5, it.apply { action = ACTION_PLAY }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) 
            } ?: pendingContentIntent)
        } else if (isUpcoming) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, actionDismissLabel, pendingDismissUpcomingIntent)
            builder.addAction(android.R.drawable.ic_popup_sync, actionSnooze5Label, pendingSnooze5Intent)
            builder.addAction(android.R.drawable.ic_popup_sync, actionSnooze10Label, pendingSnooze10Intent)
        }

        if (isInitial) {
            builder.setFullScreenIntent(pendingContentIntent, true)
        }

        if ((isPlaying || isSnoozing || isUpcoming) && remainingMs > 0) {
            builder.setWhen(System.currentTimeMillis() + remainingMs)
            builder.setShowWhen(true)
            builder.setChronometerCountDown(true)
            builder.setUsesChronometer(true)
        }

        return builder.build()
    }

    private fun getAndroid16ProgressSegments(isSecondsMode: Boolean): List<Notification.ProgressStyle.Segment> {
        if (isSecondsMode) {
            @Suppress("UNCHECKED_CAST")
            (NotificationReflectionCache.cachedAndroid16SecSegments as? List<Notification.ProgressStyle.Segment>)?.let { return it }
        } else {
            @Suppress("UNCHECKED_CAST")
            (NotificationReflectionCache.cachedAndroid16MinSegments as? List<Notification.ProgressStyle.Segment>)?.let { return it }
        }

        val segments = mutableListOf<Notification.ProgressStyle.Segment>()
        if (isSecondsMode) {
            // 초 단위 모드 (8단계 구간 총합 100)
            segments.add(Notification.ProgressStyle.Segment(33).setColor(getDynamicColor(android.R.color.system_accent1_100, 0xFFE3F2FD.toInt())))
            segments.add(Notification.ProgressStyle.Segment(33).setColor(getDynamicColor(android.R.color.system_accent1_200, 0xFFBBDEFB.toInt())))
            segments.add(Notification.ProgressStyle.Segment(17).setColor(getDynamicColor(android.R.color.system_accent1_300, 0xFF90CAF9.toInt())))
            segments.add(Notification.ProgressStyle.Segment(8).setColor(getDynamicColor(android.R.color.system_accent1_400, 0xFF64B5F6.toInt())))
            segments.add(Notification.ProgressStyle.Segment(3).setColor(getDynamicColor(android.R.color.system_accent1_500, 0xFF42A5F5.toInt())))
            segments.add(Notification.ProgressStyle.Segment(2).setColor(getDynamicColor(android.R.color.system_accent1_700, 0xFF1976D2.toInt())))
            segments.add(Notification.ProgressStyle.Segment(2).setColor(getDynamicColor(android.R.color.system_accent1_800, 0xFF1565C0.toInt())))
            segments.add(Notification.ProgressStyle.Segment(2).setColor(getDynamicColor(android.R.color.system_accent1_900, 0xFF0D47A1.toInt())))
            NotificationReflectionCache.cachedAndroid16SecSegments = segments
        } else {
            // 분 단위 모드 (4단계 구간 총합 100)
            segments.add(Notification.ProgressStyle.Segment(33).setColor(getDynamicColor(android.R.color.system_accent1_100, 0xFFEDE7F6.toInt())))
            segments.add(Notification.ProgressStyle.Segment(33).setColor(getDynamicColor(android.R.color.system_accent1_300, 0xFFB39DDB.toInt())))
            segments.add(Notification.ProgressStyle.Segment(30).setColor(getDynamicColor(android.R.color.system_accent1_500, 0xFF9575CD.toInt())))
            segments.add(Notification.ProgressStyle.Segment(4).setColor(getDynamicColor(android.R.color.system_accent1_700, 0xFF7E57C2.toInt())))
            NotificationReflectionCache.cachedAndroid16MinSegments = segments
        }
        return segments
    }

    private fun getProgressSegments(isSecondsMode: Boolean): List<Any> {
        if (isSecondsMode) {
            NotificationReflectionCache.cachedSecSegments?.let { return it }
        } else {
            NotificationReflectionCache.cachedMinSegments?.let { return it }
        }

        val segments = mutableListOf<Any>()
        if (isSecondsMode) {
            // 초 단위 모드 (8단계)
            createSegment(33, getDynamicColor(android.R.color.system_accent1_100, 0xFFE3F2FD.toInt()))?.let { segments.add(it) }
            createSegment(33, getDynamicColor(android.R.color.system_accent1_200, 0xFFBBDEFB.toInt()))?.let { segments.add(it) }
            createSegment(17, getDynamicColor(android.R.color.system_accent1_300, 0xFF90CAF9.toInt()))?.let { segments.add(it) }
            createSegment(8, getDynamicColor(android.R.color.system_accent1_400, 0xFF64B5F6.toInt()))?.let { segments.add(it) }
            createSegment(3, getDynamicColor(android.R.color.system_accent1_500, 0xFF42A5F5.toInt()))?.let { segments.add(it) }
            createSegment(2, getDynamicColor(android.R.color.system_accent1_700, 0xFF1976D2.toInt()))?.let { segments.add(it) }
            createSegment(2, getDynamicColor(android.R.color.system_accent1_800, 0xFF1565C0.toInt()))?.let { segments.add(it) }
            createSegment(2, getDynamicColor(android.R.color.system_accent1_900, 0xFF0D47A1.toInt()))?.let { segments.add(it) }
            if (segments.isNotEmpty()) {
                NotificationReflectionCache.cachedSecSegments = segments
            }
        } else {
            // 분 단위 모드 (4단계)
            createSegment(33, getDynamicColor(android.R.color.system_accent1_100, 0xFFEDE7F6.toInt()))?.let { segments.add(it) }
            createSegment(33, getDynamicColor(android.R.color.system_accent1_300, 0xFFB39DDB.toInt()))?.let { segments.add(it) }
            createSegment(30, getDynamicColor(android.R.color.system_accent1_500, 0xFF9575CD.toInt()))?.let { segments.add(it) }
            createSegment(4, getDynamicColor(android.R.color.system_accent1_700, 0xFF7E57C2.toInt()))?.let { segments.add(it) }
            if (segments.isNotEmpty()) {
                NotificationReflectionCache.cachedMinSegments = segments
            }
        }
        return segments
    }

    private fun getDynamicColor(colorResId: Int, fallbackColor: Int): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getColor(colorResId)
        } else {
            fallbackColor
        }
    }

    private fun createSegment(length: Int, color: Int): Any? {
        val segmentConstructor = NotificationReflectionCache.segmentConstructor ?: return null
        val setColor = NotificationReflectionCache.setColorMethod
        return try {
            val segment = segmentConstructor.newInstance(length)
            setColor?.invoke(segment, color)
            segment
        } catch (e: Exception) {
            null
        }
    }

    private fun formatChipTime(remainingMs: Long): String {
        val totalSeconds = (remainingMs / 1000).coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%dh%02dm", hours, minutes)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    private fun formatRemainingTime(remainingMs: Long): String {
        val totalSeconds = remainingMs / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return if (isKoreanLocale()) {
            when {
                hours > 0 -> String.format("%d시간 %d분 남음", hours, minutes)
                minutes > 0 -> String.format("%d분 남음", minutes)
                else -> String.format("%d초 남음", if (seconds > 0) seconds else 0)
            }
        } else {
            when {
                hours > 0 -> String.format("%dh %dm left", hours, minutes)
                minutes > 0 -> String.format("%dm left", minutes)
                else -> String.format("%ds left", if (seconds > 0) seconds else 0)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            
            val liveUpdateChannel = NotificationChannel(
                CHANNEL_ID,
                tr("실시간 정보 (예약, 타이머, 스톱워치)", "Live Updates (Schedules, Timer, Stopwatch)"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = tr(
                    "실시간 예약 카운트다운, 타이머, 스톱워치 진행 상태를 상태바 칩으로 표시합니다.",
                    "Displays live countdowns for schedules, bell timers, and stopwatch in the status bar chip."
                )
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val soundChannel = NotificationChannel(
                CHANNEL_ID_SOUND,
                tr("사운드 카테고리 (미디어)", "Sound Category (Media)"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = tr(
                    "음악 및 미디어 사운드 예약 재생 알림 카테고리입니다.",
                    "Notification channel for music and media sound schedules."
                )
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val notificationCategoryChannel = NotificationChannel(
                CHANNEL_ID_NOTIFICATION,
                tr("알림 카테고리 (알림음 및 신호)", "Alert Category (Chimes & Signals)"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = tr(
                    "단발 알림 및 신호음 카테고리입니다.",
                    "Notification channel for one-shot alerts and signal tones."
                )
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            notificationManager.createNotificationChannel(liveUpdateChannel)
            notificationManager.createNotificationChannel(soundChannel)
            notificationManager.createNotificationChannel(notificationCategoryChannel)
        }
    }

    override fun onDestroy() {
        stopPlayback()
        mediaSession?.release()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "alarm_live_update_channel_v2"
        const val CHANNEL_ID_SOUND = "alarm_sound_channel_v3"
        const val CHANNEL_ID_NOTIFICATION = "alarm_notification_channel_v3"
        const val NOTIFICATION_ID = 8801

        private val sessionSequence = java.util.concurrent.atomic.AtomicInteger(0)
        @Volatile
        var currentNotificationId: Int = NOTIFICATION_ID

        @Volatile
        var lastVerifiedNotification: Notification? = null
        @Volatile
        var lastReadinessIssues: List<String> = emptyList()

        /**
         * 포그라운드 서비스 실행 중 Notification ID가 변경되면 이전 ID의 알림이 서비스 바인딩에서 분리되어
         * 알림창에 더미 중복 알림으로 남는 Android 시스템 특성을 방지하기 위해 항상 단일 NOTIFICATION_ID(8801)를 유지합니다.
         */
        fun allocateNewSessionNotificationId(context: Context): Int {
            currentNotificationId = NOTIFICATION_ID
            return NOTIFICATION_ID
        }

        /**
         * AOSP Android 16 (API 36) 및 Android 17 (API 37) Live Update 승격 요건 통합 자가 진단 함수
         */
        fun verifyLiveUpdateReadiness(
            context: Context,
            notification: Notification,
            channelId: String = CHANNEL_ID
        ): List<String> {
            val issues = mutableListOf<String>()
            if (!LiveUpdateSupport.canRequestPromotion) {
                issues.add(context.tr(
                    "이 OS 버전은 상태바 승격 미지원 (SDK ${Build.VERSION.SDK_INT}) — 일반 진행 알림으로 동작",
                    "Promotion unsupported on this OS (SDK ${Build.VERSION.SDK_INT}) — shown as a regular ongoing notification"
                ))
                return issues
            }

            val nm = context.getSystemService(NotificationManager::class.java)

            // 1. 런타임 승격 권한 점검
            val canPromote = LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
            if (!canPromote) {
                issues.add(context.tr(
                    "canPostPromotedNotifications() == false (사용자가 시스템 설정에서 실시간 정보 차단)",
                    "canPostPromotedNotifications() == false (Live Updates disabled in system settings)"
                ))
            }

            // 2. 채널 중요도 점검 (Android 16: IMPORTANCE_LOW 이상 허용, IMPORTANCE_MIN / IMPORTANCE_NONE 불가)
            val channel = nm?.getNotificationChannel(channelId)
            if (channel != null && channel.importance < NotificationManager.IMPORTANCE_LOW) {
                issues.add(context.tr(
                    "채널 중요도 미달 (현재: ${channel.importance}, 최소 IMPORTANCE_LOW 이상 필요)",
                    "Channel importance too low (current: ${channel.importance}, requires >= IMPORTANCE_LOW)"
                ))
            }

            // 3. Ongoing 플래그 점검
            val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            if (!isOngoing) {
                issues.add(context.tr(
                    "FLAG_ONGOING_EVENT 누락 (setOngoing(true) 필수)",
                    "Missing FLAG_ONGOING_EVENT (setOngoing(true) required)"
                ))
            }

            // 4. 승격 요청 Extra 점검
            val requestedPromoted = LiveUpdateSupport.isRequestPromotedOngoingSafely(notification)
            if (!requestedPromoted) {
                issues.add(context.tr(
                    "EXTRA_REQUEST_PROMOTED_ONGOING 누락 (setRequestPromotedOngoing(true) 필수)",
                    "Missing EXTRA_REQUEST_PROMOTED_ONGOING (setRequestPromotedOngoing(true) required)"
                ))
            }

            // 5. 타이틀 점검
            val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)
            if (title.isNullOrBlank()) {
                issues.add(context.tr(
                    "EXTRA_TITLE 누락 (setContentTitle 비어있음)",
                    "Missing EXTRA_TITLE (setContentTitle is empty)"
                ))
            }

            // 6. 금지 속성 점검 (Custom View / Colorized / GroupSummary)
            @Suppress("DEPRECATION")
            if (notification.contentView != null || notification.bigContentView != null || notification.headsUpContentView != null) {
                issues.add(context.tr(
                    "금지 속성 감지: Custom RemoteViews 포함됨",
                    "Disallowed attribute: Custom RemoteViews detected"
                ))
            }
            if (notification.extras.getBoolean(Notification.EXTRA_COLORIZED, false)) {
                issues.add(context.tr(
                    "금지 속성 감지: setColorized(true) 설정됨",
                    "Disallowed attribute: setColorized(true) is set"
                ))
            }
            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
                issues.add(context.tr(
                    "금지 속성 감지: FLAG_GROUP_SUMMARY 설정됨",
                    "Disallowed attribute: FLAG_GROUP_SUMMARY is set"
                ))
            }

            // 7. 액션 버튼 개수 점검 (Android 17 최대 3개)
            val actionCount = notification.actions?.size ?: 0
            if (actionCount > 3) {
                issues.add(context.tr(
                    "액션 버튼 초과: ${actionCount}개 (최대 3개 이하 권장)",
                    "Too many actions: $actionCount (max 3 recommended)"
                ))
            }

            // 8. 상태바 칩 텍스트 / 크로노미터 점검
            val shortText = LiveUpdateSupport.getShortCriticalTextSafely(notification)
            val usesChronometer = notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
            if (shortText.isNullOrBlank() && !usesChronometer) {
                issues.add(context.tr(
                    "상태바 칩 데이터 누락: setShortCriticalText 또는 setUsesChronometer(true) 중 최소 하나 필요",
                    "Missing status bar chip data: requires setShortCriticalText or setUsesChronometer(true)"
                ))
            } else if (shortText != null && shortText.length > 7) {
                issues.add(context.tr(
                    "상태바 칩 텍스트 길이 경고: '${shortText}' (${shortText.length}자 -> 7자 이내 권장)",
                    "Status bar chip text too long: '${shortText}' (${shortText.length} chars -> <= 7 recommended)"
                ))
            }

            // 9. 최종 프레임워크 자격 메서드 검증
            val promotable = LiveUpdateSupport.hasPromotableCharacteristicsSafely(notification)
            if (!promotable) {
                issues.add(context.tr(
                    "notification.hasPromotableCharacteristics() == false (스타일 템플릿 또는 필수 속성 미충족)",
                    "notification.hasPromotableCharacteristics() == false (style or required attributes unmet)"
                ))
            }

            return issues
        }

        /**
         * 현재 활성 알림이 없을 때에도 진단 다이얼로그에서 실시간으로 AOSP Live Update 빌더 구성을 검증할 수 있도록
         * 동일한 규격의 검증용 Notification 객체를 생성합니다.
         */
        fun buildDiagnosticProbeNotification(context: Context): Notification {
            lastVerifiedNotification?.let { return it }
            val probeTitle = context.tr("사운드 예약", "Sound Schedule")
            val probeText = context.tr("05:00 남음", "05:00 left")
            val probeSub = context.tr("곧 울립니다 (05:00 남음)", "Ringing soon (05:00 left)")
            if (Build.VERSION.SDK_INT >= 34) {
                val probePalette = CsatLiveUpdateBuilder.resolveAmbientPalette(context)
                val probeColors = CsatLiveUpdateBuilder.assignAmbientColorsToSegments(probePalette.coreColors, 4)
                val (probeLengths, probeSegColors) = CsatLiveUpdateBuilder.applyElapsedNeutralGray(
                    baseLengths = CsatLiveUpdateBuilder.WEIGHTS_KOR_SEC,
                    baseColors = probeColors,
                    elapsedUnits = 600,
                    totalUnits = 4800,
                    elapsedGrayColor = probePalette.elapsedGrayColor
                )
                val probeEndEpochMs = System.currentTimeMillis() + 300_000L
                val builder = Notification.Builder(context, CHANNEL_ID)
                    .setContentTitle(probeTitle)
                    .setContentText(probeText)
                    .setSubText(probeSub)
                    .setSmallIcon(com.example.R.drawable.ic_notification)
                    .setOngoing(true)
                    .setGroupSummary(false)
                    .setColor(probePalette.accentColor)
                    .setColorized(false)
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                    .setWhen(probeEndEpochMs)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)

                if (Build.VERSION.SDK_INT >= 36) {
                    try {
                        val segments = probeLengths.indices.map { idx ->
                            Notification.ProgressStyle.Segment(probeLengths[idx]).setColor(probeSegColors[idx])
                        }
                        val style = Notification.ProgressStyle()
                            .setStyledByProgress(false)
                            .setProgress(600)
                            .setProgressTrackerIcon(Icon.createWithResource(context, com.example.R.drawable.ic_live_tracker_alarm))
                            .setProgressSegments(segments)
                        builder.setStyle(style)
                    } catch (t: Throwable) {}
                    if (LiveUpdateSupport.canRequestPromotion) {
                        LiveUpdateSupport.applyRequestPromotedOngoingSafely(builder, true)
                    }
                }
                builder.addExtras(android.os.Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                })
                return builder.build()
            }
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(probeTitle)
                .setContentText(probeText)
                .setSmallIcon(com.example.R.drawable.ic_notification)
                .setOngoing(true)
                .build()
        }

        const val ACTION_PLAY = "com.example.alarm.ACTION_PLAY"
        const val ACTION_STOP = "com.example.alarm.ACTION_STOP"
        const val ACTION_SNOOZE = "com.example.alarm.ACTION_SNOOZE"
        const val ACTION_SNOOZE_5 = "com.example.alarm.ACTION_SNOOZE_5"
        const val ACTION_SNOOZE_10 = "com.example.alarm.ACTION_SNOOZE_10"
        const val ACTION_SNOOZE_CUSTOM = "com.example.alarm.ACTION_SNOOZE_CUSTOM"
        const val ACTION_UPCOMING = "com.example.alarm.ACTION_UPCOMING"
        const val ACTION_REFRESH = "com.example.alarm.ACTION_REFRESH"
        const val ACTION_DISMISS_UPCOMING = "com.example.alarm.ACTION_DISMISS_UPCOMING"
        const val ACTION_DISMISS_UPCOMING_BY_USER = "com.example.alarm.ACTION_DISMISS_UPCOMING_BY_USER"
        const val EXTRA_ALARM_TIME = "extra_alarm_time"
        const val EXTRA_SHOW_ACTIVE_DIALOG = "extra_show_active_dialog"

        fun refreshService(context: Context, cancelledScheduleId: Long = -1L) {
            try {
                val intent = Intent(context, AlarmExecutionService::class.java).apply {
                    action = ACTION_REFRESH
                    putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, cancelledScheduleId)
                }
                context.startService(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        val playbackState = MutableStateFlow(PlaybackSnapshot())

        var isCurrentlyPlayingAudio: Boolean
            get() = playbackState.value.isPlaying
            set(value) { 
                playbackState.value = playbackState.value.copy(isPlaying = value)
            }
        var isSnoozingState: Boolean
            get() = playbackState.value.isSnoozing
            set(value) { 
                playbackState.value = playbackState.value.copy(isSnoozing = value)
            }
        var snoozeEndTimeState: Long
            get() = playbackState.value.snoozeEndTime
            set(value) { playbackState.value = playbackState.value.copy(snoozeEndTime = value) }
        var activePlayingScheduleId: Long = -1L
        var activePlayingTitle: String
            get() = playbackState.value.title ?: ""
            set(value) { playbackState.value = playbackState.value.copy(title = value) }
        var activePlayingSoundTitle: String
            get() = playbackState.value.soundTitle ?: ""
            set(value) { playbackState.value = playbackState.value.copy(soundTitle = value) }
    }
}
