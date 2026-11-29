package com.example.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.utils.tr

class UpcomingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: context.tr("사운드 예약", "Sound Schedule")
        val hour = intent.getIntExtra(EXTRA_HOUR, 0)
        val minute = intent.getIntExtra(EXTRA_MINUTE, 0)

        if (scheduleId != -1L) {
            showUpcomingNotification(context, scheduleId, title, hour, minute)
        }
    }

    companion object {
        const val EXTRA_SCHEDULE_ID = "upcoming_schedule_id"
        const val EXTRA_TITLE = "upcoming_title"
        const val EXTRA_HOUR = "upcoming_hour"
        const val EXTRA_MINUTE = "upcoming_minute"
        const val CHANNEL_ID = "upcoming_alarm_channel"

        fun showUpcomingNotification(context: Context, scheduleId: Long, title: String, hour: Int, minute: Int) {
            AlarmExecutionService.refreshService(context)
        }

        fun dismissUpcomingNotification(context: Context, scheduleId: Long) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(scheduleId.toInt() + 100000)

            val serviceIntent = Intent(context, AlarmExecutionService::class.java).apply {
                action = AlarmExecutionService.ACTION_DISMISS_UPCOMING_BY_USER
                putExtra(AlarmScheduler.EXTRA_SCHEDULE_ID, scheduleId)
            }
            try {
                context.startService(serviceIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
