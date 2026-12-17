package com.mins822.csattime.studyplan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.StudyPlanStandaloneScreen

/**
 * 학습 계획 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.studyplan`
 */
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
