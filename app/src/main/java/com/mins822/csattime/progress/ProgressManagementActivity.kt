package com.mins822.csattime.progress

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.features.study.StudyViewModel
import com.example.ui.screens.ProgressManagementStandaloneScreen

/**
 * 진도 관리 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.progress`
 */
class ProgressManagementActivity : ComponentActivity() {
    private val studyViewModel: StudyViewModel by viewModels()
    private val initialMaterialIdState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            FeatureActivityHost(
                activity = this,
                requires = setOf(com.example.data.local.AppContainer.Need.LEARNING),
                shaders = setOf(com.example.ui.ShaderKind.AMBIENT, com.example.ui.ShaderKind.CLOTH_LIFT)
            ) {
                val allDisplayMode by studyViewModel.progressAllDisplayMode.collectAsStateWithLifecycle()
                val primaryFirstType by studyViewModel.progressPrimaryFirstType.collectAsStateWithLifecycle()

                ProgressManagementStandaloneScreen(
                    initialMaterialId = initialMaterialIdState.value,
                    progressAllDisplayMode = allDisplayMode,
                    progressPrimaryFirstType = primaryFirstType,
                    onBack = { finish() },
                    onOpenSubjectManagement = { subjectId ->
                        AllServicesActivityLauncher.launchSubjectManagement(this, subjectId)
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
        initialMaterialIdState.value = sourceIntent?.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID)
    }
}
