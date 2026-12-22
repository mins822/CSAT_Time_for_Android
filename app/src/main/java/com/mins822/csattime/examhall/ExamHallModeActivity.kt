package com.mins822.csattime.examhall

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.features.exam.ExamOperationViewModel
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ExamOperationStandaloneScreen

/**
 * 시험 운영 > 시험장 모드 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.examhall`
 */
class ExamHallModeActivity : ComponentActivity() {
    private val examOperationViewModel: ExamOperationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        examOperationViewModel.setActiveExamItem(ExamOperationItemId.EXAM_HALL_MODE)

        setContent {
            FeatureActivityHost(
                activity = this,
                requires = setOf(com.example.data.local.AppContainer.Need.TIMER_SESSION),
                shaders = setOf(
                    com.example.ui.ShaderKind.AMBIENT,
                    com.example.ui.ShaderKind.CLOTH_LIFT,
                    com.example.ui.ShaderKind.CSAT_MEMBRANE
                )
            ) {
                ExamOperationStandaloneScreen(
                    initialItem = ExamOperationItemId.EXAM_HALL_MODE,
                    examOperationViewModel = examOperationViewModel,
                    onBack = { finish() },
                    onOpenSoundLibrary = {
                        AllServicesActivityLauncher.launchSoundLibrary(this)
                    },
                    onJumpToBellTab = { startNodeId ->
                        AllServicesActivityLauncher.launchBell(this, startNodeId = startNodeId)
                        finish()
                    }
                )
            }
        }
    }
}
