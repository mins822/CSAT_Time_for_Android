package com.example.ui.activities

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.ProgressManagementStandaloneScreen

class ProgressManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialMaterialId = intent?.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID)

        setContent {
            FeatureActivityHost(activity = this) {
                val prefs = remember { getSharedPreferences("app_settings", Context.MODE_PRIVATE) }
                val allDisplayMode = remember {
                    ProgressAllDisplayMode.fromKey(prefs.getString("progressAllDisplayMode", ProgressAllDisplayMode.SIDE_BY_SIDE.name))
                }
                val primaryFirstType = remember {
                    runCatching {
                        MaterialType.valueOf(prefs.getString("progressPrimaryFirstType", MaterialType.COURSE.name) ?: MaterialType.COURSE.name)
                    }.getOrDefault(MaterialType.COURSE)
                }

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
