package com.mins822.csattime.subject

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.SubjectManagementStandaloneScreen

/**
 * 과목 관리 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.subject`
 */
class SubjectManagementActivity : ComponentActivity() {
    private val initialSubjectIdState = mutableStateOf<String?>(null)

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
                SubjectManagementStandaloneScreen(
                    initialSubjectId = initialSubjectIdState.value,
                    onBack = { finish() },
                    onOpenProgressMaterial = { materialId ->
                        AllServicesActivityLauncher.launchProgressManagement(this, materialId)
                    },
                    onOpenProgressManagement = {
                        AllServicesActivityLauncher.launchProgressManagement(this)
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
        initialSubjectIdState.value = sourceIntent?.getStringExtra(AllServicesActivityLauncher.EXTRA_SUBJECT_ID)
    }
}
