package com.mins822.csattime.schedule

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.screens.ScheduleManagementStandaloneScreen

/**
 * 일정 관리(시험·모의고사/수업·학원/개인/D-Day/일정 알림) 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.schedule`
 */
class ScheduleManagementActivity : ComponentActivity() {
    private val activeItemState = mutableStateOf(ScheduleManagementItemId.EXAM_MOCK_SCHEDULE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            FeatureActivityHost(activity = this) {
                ScheduleManagementStandaloneScreen(
                    initialItem = activeItemState.value,
                    onBack = { finish() },
                    onOpenReservation = {
                        AllServicesActivityLauncher.launchReservation(this)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(sourceIntent: Intent?) {
        val rawItem = sourceIntent?.getStringExtra(AllServicesActivityLauncher.EXTRA_SCHEDULE_ITEM)
        activeItemState.value = ScheduleManagementItemId.entries.firstOrNull { it.name == rawItem }
            ?: ScheduleManagementItemId.EXAM_MOCK_SCHEDULE
    }
}
