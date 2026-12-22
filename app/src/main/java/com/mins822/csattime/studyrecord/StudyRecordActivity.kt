package com.mins822.csattime.studyrecord

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.StudyRecordStandaloneScreen

/**
 * 학습 기록 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.studyrecord`
 */
class StudyRecordActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FeatureActivityHost(
                activity = this,
                requires = setOf(
                    com.example.data.local.AppContainer.Need.LEARNING,
                    com.example.data.local.AppContainer.Need.TIMER_SESSION
                ),
                shaders = setOf(com.example.ui.ShaderKind.AMBIENT, com.example.ui.ShaderKind.CLOTH_LIFT)
            ) {
                StudyRecordStandaloneScreen(
                    onBack = { finish() },
                    onOpenSubjectManagement = { subjectId ->
                        AllServicesActivityLauncher.launchSubjectManagement(this, subjectId)
                    },
                    onOpenProgressManagement = {
                        AllServicesActivityLauncher.launchProgressManagement(this)
                    },
                    onAfterSave = {
                        AllServicesActivityLauncher.launchMainAllServicesDestination(
                            context = this,
                            destinationKey = com.example.ui.screens.AllServicesDestination
                                .Learning(com.example.ui.screens.LearningManagementItemId.STUDY_RECORD)
                                .serialize()
                        )
                        finish()
                    }
                )
            }
        }
    }
}
