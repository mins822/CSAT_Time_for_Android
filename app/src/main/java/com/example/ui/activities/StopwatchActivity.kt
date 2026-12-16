package com.example.ui.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.data.local.AppContainer
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.TimerScreen
import com.example.ui.viewmodel.SoundViewModel

class StopwatchActivity : ComponentActivity() {
    private val soundViewModel: SoundViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPlanContextFromIntent(intent)
        setContent {
            FeatureActivityHost(activity = this) {
                TimerScreen(
                    onPlayAlarmSound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
                    viewModel = soundViewModel,
                    isStopwatchMode = true,
                    isActiveTab = true,
                    onNavigateToReservationTab = {
                        AllServicesActivityLauncher.launchMainReservationTab(this)
                    },
                    onSwitchToBellMode = {
                        AllServicesActivityLauncher.launchMainBellTab(this)
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyPlanContextFromIntent(intent)
    }

    private fun applyPlanContextFromIntent(sourceIntent: Intent?) {
        if (sourceIntent == null) return
        val planId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_PLAN_ID)
        val planItemId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_PLAN_ITEM_ID)
        val subjectId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_SUBJECT_ID)
        val materialId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_MATERIAL_ID)
        val chapterId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_CHAPTER_ID)
        val label = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_STOPWATCH_LABEL).orEmpty()
        if (planId != null || planItemId != null || subjectId != null || materialId != null || chapterId != null || label.isNotBlank()) {
            AppContainer.get(this).timerRuntimeController.attachPlanContext(
                planId = planId,
                planItemId = planItemId,
                subjectId = subjectId,
                materialId = materialId,
                chapterId = chapterId,
                label = label
            )
        }
    }
}
