package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import com.example.utils.tr

class SoundAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "MediaSoundAlarm:AlarmWakeLock"
        )
        wakeLock.acquire(10000) // 10 seconds wake lock to launch service

        val scheduleId = intent.getLongExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, -1L)

        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: context.tr("사운드 예약", "Sound Schedule")
        val soundUri = intent.getStringExtra(AlarmScheduler.EXTRA_SOUND_URI) ?: "builtin_chime"
        val soundTitle = intent.getStringExtra(AlarmScheduler.EXTRA_SOUND_TITLE) ?: "Chime"
        val volume = intent.getFloatExtra(AlarmScheduler.EXTRA_VOLUME, 0.8f)
        val vibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_VIBRATE, true)
        val audioDevice = intent.getStringExtra(AlarmScheduler.EXTRA_AUDIO_DEVICE) ?: "DEFAULT"
        val repeatCount = intent.getIntExtra(AlarmScheduler.EXTRA_REPEAT_COUNT, 1)

        PlaybackLogger.logEventIfEnabled(
            context,
            "REAL_ALARM_RECEIVED",
            "scheduleId=$scheduleId, soundUri=$soundUri, device=$audioDevice"
        )

        val serviceIntent = Intent(context, AlarmExecutionService::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(AlarmScheduler.EXTRA_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_SOUND_URI, soundUri)
            putExtra(AlarmScheduler.EXTRA_SOUND_TITLE, soundTitle)
            putExtra(AlarmScheduler.EXTRA_VOLUME, volume)
            putExtra(AlarmScheduler.EXTRA_VIBRATE, vibrate)
            putExtra(AlarmScheduler.EXTRA_AUDIO_DEVICE, audioDevice)
            putExtra(AlarmScheduler.EXTRA_REPEAT_COUNT, repeatCount)
            action = AlarmExecutionService.ACTION_PLAY
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }
}
