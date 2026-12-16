package com.example.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.StudyPlanStandaloneScreen

class StudyPlanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FeatureActivityHost(activity = this) {
                StudyPlanStandaloneScreen(
                    onBack = { finish() },
                    onOpenSubjectManagement = { subjectId ->
                        AllServicesActivityLauncher.launchSubjectManagement(this, subjectId)
                    },
                    onOpenProgressManagement = {
                        AllServicesActivityLauncher.launchProgressManagement(this)
                    },
                    onOpenStudyRecords = {
                        AllServicesActivityLauncher.launchStudyRecord(this)
                    }
                )
            }
        }
    }
}
