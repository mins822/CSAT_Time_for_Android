package com.mins822.csattime.dday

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
import com.example.ui.screens.DdayStandaloneScreen
import com.example.ui.screens.ScheduleManagementItemId

/**
 * 일정 관리 > D-Day 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.dday`
 */
class DdayActivity : ComponentActivity() {
    private val scheduleViewModel: ScheduleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        scheduleViewModel.setActiveScheduleItem(ScheduleManagementItemId.D_DAY)

        setContent {
            FeatureActivityHost(
                activity = this,
                requires = emptySet(),
                shaders = setOf(com.example.ui.ShaderKind.AMBIENT, com.example.ui.ShaderKind.CLOTH_LIFT)
            ) {
                DdayStandaloneScreen(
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
        ScheduleActivityEmbedding.onScheduleActivityResumed(this, ScheduleManagementItemId.D_DAY)
    }

    override fun onDestroy() {
        ScheduleActivityEmbedding.onScheduleActivityDestroyed(this, ScheduleManagementItemId.D_DAY)
        super.onDestroy()
    }
}
