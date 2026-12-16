package com.example.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.SubjectManagementStandaloneScreen

class SubjectManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialSubjectId = intent?.getStringExtra(AllServicesActivityLauncher.EXTRA_SUBJECT_ID)

        setContent {
            FeatureActivityHost(activity = this) {
                SubjectManagementStandaloneScreen(
                    initialSubjectId = initialSubjectId,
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
}
