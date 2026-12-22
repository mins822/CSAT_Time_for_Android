package com.mins822.csattime.stopwatch

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.features.stopwatch.StopwatchScreen
import com.example.ui.features.stopwatch.StopwatchViewModel
import com.example.ui.viewmodel.SoundViewModel

/**
 * 스톱워치 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.stopwatch`
 */
class StopwatchActivity : ComponentActivity() {
    private val stopwatchViewModel: StopwatchViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyPlanContextFromIntent(intent)
        setContent {
            FeatureActivityHost(
                activity = this,
                requires = setOf(
                    com.example.data.local.AppContainer.Need.TIMER_SESSION,
                    com.example.data.local.AppContainer.Need.LEARNING
                ),
                shaders = setOf(
                    com.example.ui.ShaderKind.AMBIENT,
                    com.example.ui.ShaderKind.CLOTH_LIFT,
                    com.example.ui.ShaderKind.CSAT_MEMBRANE
                )
            ) {
                StopwatchScreen(
                    onPlayAlarmSound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
                    viewModel = soundViewModel,
                    stopwatchViewModel = stopwatchViewModel,
                    isActiveTab = true,
                    onNavigateToReservationTab = {
                        AllServicesActivityLauncher.launchReservation(this)
                    },
                    onSwitchToBellMode = {
                        AllServicesActivityLauncher.launchBell(this)
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyPlanContextFromIntent(intent)
    }

    private fun applyPlanContextFromIntent(sourceIntent: Intent?) {
        if (sourceIntent == null) return
        val planId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_PLAN_ID)
        val planItemId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_PLAN_ITEM_ID)
        val subjectId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SUBJECT_ID)
        val materialId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID)
        val chapterId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_CHAPTER_ID)
        val label = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_STOPWATCH_LABEL).orEmpty()
        stopwatchViewModel.attachPlanContext(
            planId = planId,
            planItemId = planItemId,
            subjectId = subjectId,
            materialId = materialId,
            chapterId = chapterId,
            label = label
        )
    }
}
