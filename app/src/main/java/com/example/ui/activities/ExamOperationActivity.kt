package com.example.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ExamOperationStandaloneScreen

class ExamOperationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rawItem = intent?.getStringExtra(AllServicesActivityLauncher.EXTRA_EXAM_ITEM)
        val initialItem = ExamOperationItemId.entries.firstOrNull { it.name == rawItem }
            ?: ExamOperationItemId.BELL_MANAGEMENT
        val infoSectionIndex = intent?.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1) ?: -1

        setContent {
            FeatureActivityHost(activity = this) {
                ExamOperationStandaloneScreen(
                    initialItem = initialItem,
                    initialInfoSectionIndex = infoSectionIndex,
                    onBack = { finish() },
                    onOpenSoundLibrary = {
                        AllServicesActivityLauncher.launchMainSoundLibraryTab(this)
                        finish()
                    },
                    onJumpToBellTab = {
                        AllServicesActivityLauncher.launchMainBellTab(this)
                        finish()
                    }
                )
            }
        }
    }
}
