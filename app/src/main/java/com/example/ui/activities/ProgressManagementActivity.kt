package com.example.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppContainer
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.ProgressManagementStandaloneScreen

class ProgressManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialMaterialId = intent?.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID)

        setContent {
            FeatureActivityHost(activity = this) {
                val settingsRepo = remember { AppContainer.get(this@ProgressManagementActivity).appSettingsRepository }
                val allDisplayMode by settingsRepo.progressAllDisplayMode.collectAsStateWithLifecycle()
                val primaryFirstType by settingsRepo.progressPrimaryFirstType.collectAsStateWithLifecycle()

                ProgressManagementStandaloneScreen(
                    initialMaterialId = initialMaterialId,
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
}
