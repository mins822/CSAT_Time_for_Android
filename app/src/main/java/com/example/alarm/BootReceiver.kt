package com.example.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 재부팅·업데이트·시각/시간대 변경·정확한 알람 권한 허용 시 활성 예약을 안전하게 재등록합니다.
 *
 * - 설계서 §5·§8에 따라 `goAsync()`로 프로세스 조기 종료를 방지하며,
 *   `AppContainer.Need.LEARNING` 등 무거운 초기화를 건드리지 않고 Room `soundDao()`만 직접 조회합니다.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val shouldReschedule = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)

        if (!shouldReschedule) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                NotificationChannels.ensureAll(appContext)
                val db = AppDatabase.getDatabase(appContext)
                val scheduler = AlarmScheduler(appContext)
                val schedules = db.soundDao().getAllSchedules().first()
                val groups = db.soundDao().getAllGroups().first().associateBy { it.id }

                for (schedule in schedules) {
                    val group = schedule.groupId?.let { groups[it] }
                    val isGroupEnabled = group?.isEnabled ?: true

                    if (schedule.isEnabled && isGroupEnabled) {
                        scheduler.schedule(schedule)
                    }
                }
            } catch (_: Throwable) {
                // 부팅/권한 복구 경로에서는 예외로 리시버를 크래시시키지 않습니다.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
