package com.mins822.csattime.classschedule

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
import com.example.ui.screens.ClassScheduleStandaloneScreen
import com.example.ui.screens.ScheduleManagementItemId

/**
 * 일정 관리 > 수업 및 학원 일정 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.classschedule`
 */
class ClassScheduleActivity : ComponentActivity() {
    private val scheduleViewModel: ScheduleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        scheduleViewModel.setActiveScheduleItem(ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE)

        setContent {
            FeatureActivityHost(
                activity = this,
                requires = emptySet(),
                shaders = setOf(com.example.ui.ShaderKind.AMBIENT, com.example.ui.ShaderKind.CLOTH_LIFT)
            ) {
                ClassScheduleStandaloneScreen(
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
        ScheduleActivityEmbedding.onScheduleActivityResumed(this, ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE)
    }

    override fun onDestroy() {
        ScheduleActivityEmbedding.onScheduleActivityDestroyed(this, ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE)
        super.onDestroy()
    }
}
