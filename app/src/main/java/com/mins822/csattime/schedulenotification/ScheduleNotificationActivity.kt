package com.mins822.csattime.schedulenotification

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.ScheduleActivityEmbedding
import com.example.ui.features.schedule.ScheduleViewModel
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.screens.ScheduleNotificationStandaloneScreen

/**
 * 일정 관리 > 일정 알림 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.schedulenotification`
 */
class ScheduleNotificationActivity : ComponentActivity() {
    private val scheduleViewModel: ScheduleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        scheduleViewModel.setActiveScheduleItem(ScheduleManagementItemId.SCHEDULE_ALERTS)

        setContent {
            FeatureActivityHost(
                activity = this,
                requires = emptySet(),
                shaders = setOf(com.example.ui.ShaderKind.AMBIENT, com.example.ui.ShaderKind.CLOTH_LIFT)
            ) {
                ScheduleNotificationStandaloneScreen(
                    scheduleViewModel = scheduleViewModel,
                    onBack = { finish() },
                    onOpenReservation = {
                        AllServicesActivityLauncher.launchReservation(this)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ScheduleActivityEmbedding.onScheduleActivityResumed(this, ScheduleManagementItemId.SCHEDULE_ALERTS)
    }

    override fun onDestroy() {
        ScheduleActivityEmbedding.onScheduleActivityDestroyed(this, ScheduleManagementItemId.SCHEDULE_ALERTS)
        super.onDestroy()
    }
}
