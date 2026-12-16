package com.example.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.screens.ScheduleManagementStandaloneScreen

class ScheduleManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rawItem = intent?.getStringExtra(AllServicesActivityLauncher.EXTRA_SCHEDULE_ITEM)
        val initialItem = ScheduleManagementItemId.entries.firstOrNull { it.name == rawItem }
            ?: ScheduleManagementItemId.EXAM_MOCK_SCHEDULE

        setContent {
            FeatureActivityHost(activity = this) {
                ScheduleManagementStandaloneScreen(
                    initialItem = initialItem,
                    onBack = { finish() },
                    onOpenReservation = {
                        AllServicesActivityLauncher.launchMainReservationTab(this)
                        finish()
                    }
                )
            }
        }
    }
}
