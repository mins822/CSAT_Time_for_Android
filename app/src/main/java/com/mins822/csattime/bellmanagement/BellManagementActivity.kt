package com.mins822.csattime.bellmanagement

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.features.exam.ExamOperationViewModel
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ExamOperationStandaloneScreen

/**
 * 시험 운영 > 타종 관리 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.bellmanagement`
 */
class BellManagementActivity : ComponentActivity() {
    private val examOperationViewModel: ExamOperationViewModel by viewModels()
    private val pendingInfoSection = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        examOperationViewModel.setActiveExamItem(ExamOperationItemId.BELL_MANAGEMENT)
        applyIntentExtras(intent)

        setContent {
            FeatureActivityHost(
                activity = this,
                requires = emptySet(),
                shaders = setOf(com.example.ui.ShaderKind.AMBIENT, com.example.ui.ShaderKind.CLOTH_LIFT)
            ) {
                ExamOperationStandaloneScreen(
                    initialItem = ExamOperationItemId.BELL_MANAGEMENT,
                    initialInfoSectionIndex = pendingInfoSection.intValue,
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(sourceIntent: Intent?) {
        val idx = sourceIntent?.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1) ?: -1
        if (idx >= 0) {
            pendingInfoSection.intValue = idx
        }
    }
}
