package com.example.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.model.SoundSchedule
import java.util.Calendar

class AlarmScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @SuppressLint("ScheduleExactAlarm")
    fun schedule(schedule: SoundSchedule, skipRefreshService: Boolean = false) {
        if (!schedule.isEnabled) {
            cancel(schedule, skipRefreshService)
            return
        }
        val temp = TemporaryTimeManager.getTemporaryTime(context, schedule.id)
        val effectiveHour = temp?.hour ?: schedule.hour
        val effectiveMinute = temp?.minute ?: schedule.minute
        val triggerTime = temp?.targetMs ?: calculateNextTriggerTime(schedule.hour, schedule.minute, schedule.activeDays, schedule.oneTimeDate)

        val intent = Intent(context, SoundAlarmReceiver::class.java).apply {
            putExtra(EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(EXTRA_TITLE, schedule.title)
            putExtra(EXTRA_SOUND_URI, schedule.soundUri)
            putExtra(EXTRA_SOUND_TITLE, schedule.soundTitle)
            putExtra(EXTRA_VOLUME, schedule.volume)
            putExtra(EXTRA_VIBRATE, schedule.vibrate)
            putExtra(EXTRA_AUDIO_DEVICE, schedule.audioOutputDevice)
            putExtra(EXTRA_REPEAT_COUNT, schedule.repeatCount)
            putExtra("EXTRA_SOUND_TRACKS_JSON", com.google.gson.Gson().toJson(schedule.getEffectiveSoundTracks()))
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            schedule.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerTime, pendingIntent)
            alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Schedule pre-alarm notification 30 minutes before actual alarm
        scheduleUpcomingNotification(schedule, triggerTime, effectiveHour, effectiveMinute, skipRefreshService)
        
        if (!skipRefreshService) {
            AlarmExecutionService.refreshService(context)
        }
    }

    private fun scheduleUpcomingNotification(
        schedule: SoundSchedule,
        triggerTime: Long,
        hour: Int = schedule.hour,
        minute: Int = schedule.minute,
        skipRefreshService: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val preNotificationTime = triggerTime - 30 * 60 * 1000 // 30 minutes before

        if (preNotificationTime > now) {
            val intent = Intent(context, UpcomingAlarmReceiver::class.java).apply {
                putExtra(UpcomingAlarmReceiver.EXTRA_SCHEDULE_ID, schedule.id)
                putExtra(UpcomingAlarmReceiver.EXTRA_TITLE, schedule.title)
                putExtra(UpcomingAlarmReceiver.EXTRA_HOUR, hour)
                putExtra(UpcomingAlarmReceiver.EXTRA_MINUTE, minute)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                schedule.id.toInt() + 100000,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        preNotificationTime,
                        pendingIntent
                    )
                } else {
                    alarmManager.setExact(
                        AlarmManager.RTC_WAKEUP,
                        preNotificationTime,
                        pendingIntent
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        } else if (triggerTime > now && !skipRefreshService) {
            // Within 30 minutes: handled by schedule()'s refreshService call
        }
    }

    fun cancel(schedule: SoundSchedule, skipRefreshService: Boolean = false) {
        TemporaryTimeManager.clearTemporaryTime(context, schedule.id)
        val intent = Intent(context, SoundAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            schedule.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)

        // Cancel scheduled pre-alarm AlarmManager intent
        val upcomingIntent = Intent(context, UpcomingAlarmReceiver::class.java)
        val upcomingPendingIntent = PendingIntent.getBroadcast(
            context,
            schedule.id.toInt() + 100000,
            upcomingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(upcomingPendingIntent)

        // Dismiss any active pre-alarm notification
        UpcomingAlarmReceiver.dismissUpcomingNotification(context, schedule.id)

        if (!skipRefreshService) {
            AlarmExecutionService.refreshService(context, schedule.id)
        }
    }

    fun refreshService(cancelledScheduleId: Long = -1L) {
        AlarmExecutionService.refreshService(context, cancelledScheduleId)
    }

    companion object {
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SOUND_URI = "extra_sound_uri"
        const val EXTRA_SOUND_TITLE = "extra_sound_title"
        const val EXTRA_VOLUME = "extra_volume"
        const val EXTRA_VIBRATE = "extra_vibrate"
        const val EXTRA_AUDIO_DEVICE = "extra_audio_device"
        const val EXTRA_REPEAT_COUNT = "extra_repeat_count"

        fun calculateNextTriggerTime(schedule: SoundSchedule, context: Context? = null): Long {
            val temp = TemporaryTimeManager.getTemporaryTime(context, schedule.id)
            if (temp != null && temp.targetMs > System.currentTimeMillis()) {
                return temp.targetMs
            }
            return calculateNextTriggerTime(schedule.hour, schedule.minute, schedule.activeDays, schedule.oneTimeDate)
        }

        fun calculateNextTriggerTime(
            hour: Int,
            minute: Int,
            activeDays: List<Int>,
            oneTimeDate: String? = null
        ): Long {
            val now = Calendar.getInstance()
            val calendar = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            if (!oneTimeDate.isNullOrBlank()) {
                val parts = oneTimeDate.trim().split("-")
                if (parts.size == 3) {
                    val y = parts[0].toIntOrNull()
                    val m = parts[1].toIntOrNull()
                    val d = parts[2].toIntOrNull()
                    if (y != null && m != null && d != null) {
                        calendar.set(Calendar.YEAR, y)
                        calendar.set(Calendar.MONTH, (m - 1).coerceIn(0, 11))
                        calendar.set(Calendar.DAY_OF_MONTH, d.coerceIn(1, 31))
                        if (calendar.after(now)) {
                            return calendar.timeInMillis
                        }
                    }
                }
            }

            if (activeDays.isEmpty()) {
                // One-time schedule
                if (calendar.before(now)) {
                    calendar.add(Calendar.DAY_OF_YEAR, 1)
                }
            } else {
                // Repeating on active days
                val currentDayOfWeek = now.get(Calendar.DAY_OF_WEEK) // 1=Sun, 2=Mon...
                var daysUntilNext = 0

                // If today is an active day but time passed, check future days
                if (activeDays.contains(currentDayOfWeek) && calendar.after(now)) {
                    return calendar.timeInMillis
                }

                for (i in 1..7) {
                    val nextDay = (currentDayOfWeek - 1 + i) % 7 + 1
                    if (activeDays.contains(nextDay)) {
                        daysUntilNext = i
                        break
                    }
                }

                if (daysUntilNext > 0) {
                    calendar.add(Calendar.DAY_OF_YEAR, daysUntilNext)
                } else if (calendar.before(now)) {
                    calendar.add(Calendar.DAY_OF_YEAR, 7)
                }
            }

            return calendar.timeInMillis
        }
    }
}
