package com.example.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val db = AppDatabase.getDatabase(context.applicationContext)
            val scheduler = AlarmScheduler(context.applicationContext)

            CoroutineScope(Dispatchers.IO).launch {
                val schedules = db.soundDao().getAllSchedules().first()
                val groups = db.soundDao().getAllGroups().first().associateBy { it.id }

                for (schedule in schedules) {
                    val group = schedule.groupId?.let { groups[it] }
                    val isGroupEnabled = group?.isEnabled ?: true

                    if (schedule.isEnabled && isGroupEnabled) {
                        scheduler.schedule(schedule)
                    }
                }
            }
        }
    }
}
